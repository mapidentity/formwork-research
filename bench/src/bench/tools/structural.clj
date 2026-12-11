(ns bench.tools.structural
  "Configuration D tools: reading and editing Clojure by top-level form (formwork.forms).

   clj_outline       structure of a file (one line per form) or of a directory (one line per file)
   clj_replace_form  replace a named top-level form with new code
   clj_insert_form   insert new top-level code before/after a named form or at the end

   Edits go through the same automatic checks as write/edit in configuration B."
  (:require [babashka.fs :as fs]
            [bench.tools.checked :as checked]
            [bench.tools.core :as core]
            [clojure.string :as str]
            [formwork.check :as check]
            [formwork.forms :as forms]
            [formwork.repair :as repair]))

(def ^:private skip-dirs #{".git" ".cpcache" ".clj-kondo" "target" "node_modules" ".lsp"})

(defn dir-outline
  "One line per Clojure file under `dir`: path, namespace, size and the public names it defines."
  [ctx dir]
  (let [files (->> (fs/glob dir "**" {:hidden false})
                   (filter #(and (fs/regular-file? %) (check/clojure-file? %)
                                 (not (some skip-dirs (map str (fs/components (fs/relativize dir %)))))))
                   (sort-by str))]
    (if (empty? files)
      "No Clojure files found."
      (str/join
       "\n"
       (for [f (take 200 files)
             :let [text (slurp (str f))
                   rel (core/rel ctx f)
                   lines (count (str/split-lines text))]]
         (if (or (repair/check text rel) (= "edn" (fs/extension f)))
           (str rel "  " lines " lines")
           (let [idx (forms/index text)
                 ns-name (:name (first (filter #(= "ns" (:kind %)) idx)))
                 names (->> idx (remove :private?) (remove #(#{"ns" "comment" "declare"} (:kind %))) (keep :id) distinct)]
             (str rel "  " (when ns-name (str "(ns " ns-name ")  ")) lines " lines"
                  (when (seq names) (str ": " (str/join ", " (take 40 names))
                                         (when (> (count names) 40) ", …")))))))))))

(defn outline-handler [ctx {:keys [path]}]
  (let [f (core/resolve-path ctx (if (str/blank? path) "." path))]
    (cond
      (not (fs/exists? f)) (core/fail (str "Path not found: " path))
      (fs/directory? f) (core/ok (dir-outline ctx f) {:outline :dir})
      :else (core/ok (forms/outline (slurp (str f)) {:path (core/rel ctx f)})
                     {:outline :file :read-file (core/rel ctx f)}))))

(def outline-tool
  {:name "clj_outline"
   :description "Show the structure of Clojure code without reading it all. For a file: its namespace and every top-level form with line range, kind, name, argument lists and first doc line. For a directory: every Clojure file with its namespace and the names it defines. Use it to find where things are, then `read` only the lines you need."
   :parameters {:type "object"
                :properties {:path {:type "string" :description "File or directory (relative or absolute), e.g. src or src/shop/orders.clj"}}
                :required ["path"]}
   :handler outline-handler})

(defn- form-edit
  "Runs a formwork.forms edit on a file and post-processes it like any other file change."
  [ctx path kind f]
  (let [file (core/resolve-path ctx path)]
    (if-not (fs/exists? file)
      (core/fail (str "File not found: " path) {:edit true :edit-kind kind :edit-failed :no-file})
      (let [rel (core/rel ctx file)
            apply! (fn []
                     (let [r (f (slurp (str file)) rel)]
                       (if (:error r)
                         (core/fail (:error r)
                                    {:edit true :edit-kind kind :file rel
                                     :edit-failed (cond (str/includes? (:error r) "does not read as Clojure, so") :file-unreadable
                                                        (str/includes? (:error r) "does not read") :new-code-unreadable
                                                        (str/includes? (:error r) "ambiguous") :ambiguous
                                                        :else :no-match)})
                         (do (core/write-file! ctx file (:text r))
                             (core/ok (str (case kind
                                             :replace-form (str "Replaced " (:kind (:form r)) " " (:id (:form r)) " in " path
                                                                " (was lines " (:start-line (:form r)) "–" (:end-line (:form r)) ").")
                                             :insert-form (str "Inserted at line " (:line r) " of " path "."))
                                           (when (:repaired? r)
                                             (str "\nUnbalanced delimiters in the new code were fixed automatically to match its indentation ("
                                                  (:repair-summary r) ", counted from the first line of the new code).")))
                                      {:edit true :edit-kind kind :file rel :code-repaired (boolean (:repaired? r))})))))]
        (if (:fw ctx)
          (checked/checked-change ctx file apply!)
          (apply!))))))

(defn replace-form-handler [ctx {:keys [path name code]}]
  (form-edit ctx path :replace-form (fn [text rel] (forms/replace-form text name code {:path rel}))))

(def replace-form-tool
  {:name "clj_replace_form"
   :modifies-path? true
   :description "Replace one top-level form of a Clojure file (defn, def, defmethod, deftest, defmacro, ns …) with new code. The form is identified by its name — no old text needed, and nothing outside that form can change. For a defmethod add the dispatch value, e.g. `area :circle`. Prefer this over `edit` when rewriting most of a definition."
   :parameters {:type "object"
                :properties {:path {:type "string" :description "Path to the file"}
                             :name {:type "string" :description "Name of the top-level form to replace, e.g. place-order"}
                             :code {:type "string" :description "The complete new form (may be followed by further new top-level forms)"}}
                :required ["path" "name" "code"]}
   :handler replace-form-handler})

(defn insert-form-handler [ctx {:keys [path code before after]}]
  (form-edit ctx path :insert-form
             (fn [text rel] (forms/insert-form text code {:before (when-not (str/blank? before) before)
                                                          :after (when-not (str/blank? after) after)
                                                          :path rel}))))

(def insert-form-tool
  {:name "clj_insert_form"
   :modifies-path? true
   :description "Insert new top-level code (functions, defs, tests …) into a Clojure file: before or after an existing top-level form identified by its name, or at the end of the file when neither `before` nor `after` is given."
   :parameters {:type "object"
                :properties {:path {:type "string" :description "Path to the file"}
                             :code {:type "string" :description "The complete new top-level form(s)"}
                             :before {:type "string" :description "Name of the form to insert before (optional)"}
                             :after {:type "string" :description "Name of the form to insert after (optional)"}}
                :required ["path" "code"]}
   :handler insert-form-handler})

(def tools [outline-tool replace-form-tool insert-form-tool])
