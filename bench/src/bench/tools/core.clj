(ns bench.tools.core
  "Conventional, language-agnostic coding tools (read / write / edit / bash), modelled on
   the default tool set of general-purpose harnesses such as Pi. This is the baseline
   against which Clojure-specific tools are compared.

   A tool is a map {:name :description :parameters (JSON schema) :handler (fn [ctx args])}.
   A handler returns {:text str, :error? bool, :meta map}; :meta carries instrumentation only
   and is never shown to the model."
  (:require [babashka.fs :as fs]
            [bench.sandbox :as sb]
            [clojure.string :as str]))

;; ---------------------------------------------------------------- helpers

(defn ok [text & [meta]] {:text text :error? false :meta (or meta {})})
(defn fail [text & [meta]] {:text text :error? true :meta (or meta {})})

(defn resolve-path
  "Resolve a model-supplied path inside the workspace. File tools run in the (root) harness
   process, so anything outside the workspace is refused."
  [{:keys [ws]} path]
  (when (str/blank? path)
    (throw (ex-info "Missing required parameter: path" {:user-error true})))
  (let [root (fs/canonicalize ws)
        f (fs/normalize (if (fs/absolute? path) (fs/path path) (fs/path root path)))
        f (if (fs/exists? f) (fs/canonicalize f) f)]
    (when-not (fs/starts-with? f root)
      (throw (ex-info (str "Path is outside the project directory: " path) {:user-error true})))
    f))

(defn rel [{:keys [ws]} f]
  (str (fs/relativize (fs/canonicalize ws) f)))

(defn own! [{:keys [worker]} f]
  (sb/chown! worker f))

(defn write-file! [ctx f content]
  (fs/create-dirs (fs/parent f))
  ;; parents may have been created by root; hand the whole new subtree to the agent user
  (spit (str f) content)
  (let [root (fs/canonicalize (:ws ctx))]
    (loop [p f]
      (when (and p (not= p root) (fs/starts-with? p root))
        (sb/chown! (:worker ctx) p)
        (recur (fs/parent p))))))

(def max-lines 2000)
(def max-bytes 50000)

(defn truncate-head
  "Keep the first max-lines/max-bytes. Returns [text truncated? total-lines]."
  [s]
  (let [lines (str/split-lines s)
        n (count lines)
        kept (loop [acc [] bytes 0 ls (take max-lines lines)]
               (if-let [l (first ls)]
                 (let [b (+ bytes (count l) 1)]
                   (if (> b max-bytes) acc (recur (conj acc l) b (rest ls))))
                 acc))]
    [(str/join "\n" kept) (< (count kept) n) n (count kept)]))

(defn truncate-tail
  "Keep the last max-lines/max-bytes. Returns [text truncated? total-lines kept]."
  [s]
  (let [lines (str/split-lines s)
        n (count lines)
        kept (loop [acc () bytes 0 ls (reverse (take-last max-lines lines))]
               (if-let [l (first ls)]
                 (let [b (+ bytes (count l) 1)]
                   (if (> b max-bytes) acc (recur (conj acc l) b (rest ls))))
                 acc))]
    [(str/join "\n" kept) (< (count kept) n) n (count kept)]))

;; ---------------------------------------------------------------- read

(defn read-handler [ctx {:keys [path offset limit]}]
  (let [f (resolve-path ctx path)]
    (cond
      (not (fs/exists? f)) (fail (str "File not found: " path))
      (fs/directory? f) (fail (str "Path is a directory, not a file: " path ". Use bash `ls` to list it."))
      :else
      (let [content (slurp (str f))
            lines (str/split-lines content)
            total (count lines)
            start (max 0 (dec (or offset 1)))
            sel (cond->> (drop start lines) limit (take limit))
            [text truncated? _ kept] (truncate-head (str/join "\n" sel))
            end (+ start kept)
            note (cond
                   truncated? (format "\n\n[Showing lines %d-%d of %d. Use offset=%d to continue.]" (inc start) end total (inc end))
                   (and limit (< end total)) (format "\n\n[Showing lines %d-%d of %d. Use offset=%d to continue.]" (inc start) end total (inc end))
                   :else "")]
        (if (> start total)
          (fail (format "Offset %d is beyond end of file (%d lines total)" (inc start) total))
          (ok (str text note) {:read-file (rel ctx f) :bytes (count content) :lines total}))))))

(def read-tool
  {:name "read"
   :description "Read the contents of a file. Output is truncated to 2000 lines or 50KB (whichever is hit first). Use offset/limit for large files."
   :parameters {:type "object"
                :properties {:path {:type "string" :description "Path to the file to read (relative or absolute)"}
                             :offset {:type "integer" :description "Line number to start reading from (1-indexed)"}
                             :limit {:type "integer" :description "Maximum number of lines to read"}}
                :required ["path"]}
   :handler read-handler})

;; ---------------------------------------------------------------- write

(defn write-handler [ctx {:keys [path content]}]
  (let [f (resolve-path ctx path)
        existed? (fs/exists? f)]
    (if (nil? content)
      (fail "Missing required parameter: content")
      (do (write-file! ctx f content)
          (ok (format "Successfully wrote %d bytes to %s" (count (.getBytes ^String content "UTF-8")) path)
              {:edit true :edit-kind :write :file (rel ctx f) :new-file (not existed?) :chars (count content)})))))

(def write-tool
  {:name "write"
   :modifies-path? true
   :description "Write content to a file. Creates the file if it doesn't exist, overwrites if it does. Automatically creates parent directories."
   :parameters {:type "object"
                :properties {:path {:type "string" :description "Path to the file to write (relative or absolute)"}
                             :content {:type "string" :description "Content to write to the file"}}
                :required ["path" "content"]}
   :handler write-handler})

;; ---------------------------------------------------------------- edit (exact text replacement)

(defn count-occurrences [^String s ^String sub]
  (if (empty? sub)
    0
    (loop [i 0 n 0]
      (let [j (.indexOf s sub i)]
        (if (neg? j) n (recur (+ j (count sub)) (inc n)))))))

(defn edit-handler [ctx {:keys [path oldText newText]}]
  (let [f (resolve-path ctx path)]
    (cond
      (not (fs/exists? f)) (fail (str "File not found: " path) {:edit true :edit-kind :replace :edit-failed :no-file})
      (nil? oldText) (fail "Missing required parameter: oldText" {:edit true :edit-kind :replace :edit-failed :bad-args})
      (nil? newText) (fail "Missing required parameter: newText" {:edit true :edit-kind :replace :edit-failed :bad-args})
      :else
      (let [content (slurp (str f))
            n (count-occurrences content oldText)]
        (cond
          (zero? n)
          (fail (format "Could not find the exact text in %s. The old text must match exactly including all whitespace and newlines." path)
                {:edit true :edit-kind :replace :edit-failed :no-match :file (rel ctx f)})
          (> n 1)
          (fail (format "Found %d occurrences of the text in %s. The text must be unique. Please provide more context to make it unique." n path)
                {:edit true :edit-kind :replace :edit-failed :ambiguous :file (rel ctx f)})
          (= oldText newText)
          (fail (format "No changes made to %s. The replacement produced identical content." path)
                {:edit true :edit-kind :replace :edit-failed :no-op :file (rel ctx f)})
          :else
          (let [i (.indexOf ^String content ^String oldText)
                new-content (str (subs content 0 i) newText (subs content (+ i (count oldText))))]
            (write-file! ctx f new-content)
            (ok (format "Successfully replaced text in %s." path)
                {:edit true :edit-kind :replace :file (rel ctx f)
                 :old-chars (count oldText) :new-chars (count newText)})))))))

(def edit-tool
  {:name "edit"
   :modifies-path? true
   :description "Edit a file by replacing exact text. The oldText must match exactly (including whitespace). Use this for precise, surgical edits."
   :parameters {:type "object"
                :properties {:path {:type "string" :description "Path to the file to edit (relative or absolute)"}
                             :oldText {:type "string" :description "Exact text to find and replace (must match exactly)"}
                             :newText {:type "string" :description "New text to replace the old text with"}}
                :required ["path" "oldText" "newText"]}
   :handler edit-handler})

;; ---------------------------------------------------------------- bash

(defn bash-handler [ctx {:keys [command timeout]}]
  (if (str/blank? command)
    (fail "Missing required parameter: command")
    (let [timeout-s (min (or timeout (:bash-timeout-s ctx) 120) (or (:bash-max-timeout-s ctx) 300))
          {:keys [exit out timed-out? ms]} (sb/exec! {:worker (:worker ctx) :dir (:ws ctx) :cmd command :timeout-s timeout-s})
          [text truncated? total kept] (truncate-tail out)
          text (if truncated?
                 (format "[Output truncated: showing last %d of %d lines]\n%s" kept total text)
                 text)
          text (if (str/blank? text) "(no output)" text)
          meta {:bash true :exit exit :ms ms :out-chars (count out) :timed-out timed-out?}]
      (cond
        timed-out? (fail (str text "\n\nCommand timed out after " timeout-s " seconds") meta)
        (zero? exit) (ok text meta)
        :else (fail (str text "\n\nCommand exited with code " exit) meta)))))

(def bash-tool
  {:name "bash"
   :description "Execute a bash command in the project root directory. Returns stdout and stderr. Output is truncated to the last 2000 lines or 50KB. Optionally provide a timeout in seconds."
   :parameters {:type "object"
                :properties {:command {:type "string" :description "Bash command to execute"}
                             :timeout {:type "integer" :description "Timeout in seconds (optional)"}}
                :required ["command"]}
   :handler bash-handler})

(def conventional [read-tool bash-tool edit-tool write-tool])
