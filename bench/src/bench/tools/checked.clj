(ns bench.tools.checked
  "Configuration B: the conventional tools, unchanged from the model's point of view, plus
   automatic deterministic checks after every change to a Clojure file (formwork.check):

     write/edit  delimiter repair (closers only, inferred from indentation), then new
                 clj-kondo diagnostics appended to the tool result
     bash        files changed by the command get the same treatment afterwards

   Tool names, schemas and descriptions are identical to bench.tools.core, so any difference
   in agent behaviour is caused by the content of tool results alone."
  (:require [babashka.fs :as fs]
            [bench.sandbox :as sb]
            [bench.tools.core :as core]
            [clojure.string :as str]
            [formwork.check :as check]
            [formwork.lint :as lint]))

(def ^:private skip-dirs #{".git" ".cpcache" ".clj-kondo" "target" "node_modules" ".lsp" ".shadow-cljs"})

(defn- clojure-files [ws]
  (let [root (fs/canonicalize ws)]
    (->> (fs/glob root "**" {:hidden true})
         (filter #(and (fs/regular-file? %) (check/clojure-file? %)))
         (map #(str (fs/relativize root %)))
         (remove (fn [rel] (some skip-dirs (str/split rel #"/"))))
         (filter #(< (fs/size (fs/path root %)) 400000)))))

(defn- stamp [ws rel]
  (let [f (fs/path ws rel)]
    [(fs/file-time->millis (fs/last-modified-time f)) (fs/size f)]))

(defn snapshot [ws]
  (into {} (for [rel (clojure-files ws)]
             [rel {:stamp (stamp ws rel) :text (slurp (str (fs/path ws rel)))}])))

(defn changes!
  "Compares the workspace with the snapshot in ctx, updates the snapshot and returns
   [{:path rel :old text|nil :new text}] for created/modified Clojure files."
  [{:keys [ws fw]}]
  (let [snap (:snapshot fw)
        old @snap
        files (clojure-files ws)
        changed (doall
                 (for [rel files
                       :let [st (stamp ws rel)
                             prev (get old rel)]
                       :when (not= st (:stamp prev))
                       :let [text (slurp (str (fs/path ws rel)))]
                       :when (not= text (:text prev))]
                   {:path rel :old (:text prev) :new text :stamp st}))]
    (reset! snap (into (select-keys old files)
                       (map (fn [{:keys [path new stamp]}] [path {:stamp stamp :text new}]) changed)))
    changed))

(defn- remember! [{:keys [ws fw]} rel]
  (swap! (:snapshot fw) assoc rel {:stamp (stamp ws rel) :text (slurp (str (fs/path ws rel)))}))

(defn- refresh-cache! [{:keys [ws fw]} rel]
  (try (lint/lint-paths [(fs/path ws rel)] (:project fw)) (catch Exception _ nil)))

(defn- check-opts [{:keys [fw]}]
  (select-keys fw [:project :repair? :lint? :tiers]))

(defn- check-detail
  "What the automatic check did, for the trace. For anything other than a clean result the
   text as the model produced it is kept, so that every repair and every refusal can be
   re-examined (and replayed against other repair policies) afterwards."
  [rel new-text r]
  (when (or (not= :ok (:status r)) (seq (:mismatches r)))
    (cond-> {:path rel :status (:status r) :pre-text new-text}
      (:summary r) (assoc :summary (:summary r))
      (:why r) (assoc :why (:why r))
      (seq (:mismatches r)) (assoc :mismatches (mapv :text (:mismatches r))))))

(defn after-file-tool
  "Post-processes a successful write/edit of `rel`: repair, diagnostics, note."
  [ctx result rel old-text]
  (let [f (fs/path (:ws ctx) rel)
        new-text (slurp (str f))
        r (check/change (merge (check-opts ctx) {:path rel :old-text old-text :new-text new-text}))
        reject? (and (= :unreadable (:status r))
                     (get-in ctx [:fw :reject-unreadable?])
                     old-text
                     (nil? (formwork.repair/check old-text)))]
    (cond
      reject?
      (do (core/write-file! ctx f old-text)
          (remember! ctx rel)
          (core/fail (str "Edit rejected, file left unchanged: the result would not read as Clojure — "
                          (:message (check/syntax new-text {:repair? false}))
                          ". Check the delimiters in the new text.")
                     (merge (:meta result) {:edit-failed :unreadable :check-status :rejected})))
      :else
      (do (when (= :repaired (:status r))
            (core/write-file! ctx f (:text r)))
          (remember! ctx rel)
          (when (not= :unreadable (:status r)) (refresh-cache! ctx rel))
          (-> result
              (update :text str (when (:note r) (str "\n\n" (:note r))))
              (update :meta merge (cond-> {:check-status (:status r)
                                           :check-findings (mapv #(select-keys % [:type :tier :message :row]) (:findings r))}
                                    (check-detail rel new-text r) (assoc :check-detail [(check-detail rel new-text r)]))))))))

(defn checked-change
  "Runs a file-changing operation `(f)` on Clojure file `file` and post-processes it.

   When the model sends several changes to the same file in one turn (ctx
   :more-edits-to-path?), the intermediate states are not checked: the check - and a repair,
   if needed - happens once, after the last change, against the text from before the first."
  [ctx file f]
  (let [rel (core/rel ctx file)
        pending (get-in ctx [:fw :pending])
        old-text (when (fs/exists? file) (slurp (str file)))
        result (f)
        changed? (and (fs/exists? file) (not= old-text (slurp (str file))))]
    (cond
      (:more-edits-to-path? ctx)
      (do (when changed? (swap! pending (fn [m] (if (contains? m rel) m (assoc m rel old-text)))))
          result)

      (or changed? (contains? @pending rel))
      (let [base (get @pending rel old-text)]
        (swap! pending dissoc rel)
        (after-file-tool ctx result rel base))

      :else result)))

(defn- wrap-file-tool [handler]
  (fn [ctx {:keys [path] :as args}]
    (let [f (try (core/resolve-path ctx path) (catch Exception _ nil))]
      (if (and f (check/clojure-file? f))
        (checked-change ctx f #(handler ctx args))
        (handler ctx args)))))

(defn- bash-handler [ctx args]
  (let [result (core/bash-handler ctx args)
        notes (doall
               (for [{:keys [path old new]} (take 8 (changes! ctx))
                     :let [r (check/change (merge (check-opts ctx) {:path path :old-text old :new-text new}))
                           _ (when (= :repaired (:status r))
                               (core/write-file! ctx (fs/path (:ws ctx) path) (:text r))
                               (remember! ctx path))
                           _ (when (not= :unreadable (:status r)) (refresh-cache! ctx path))]
                     :when (:note r)]
                 {:path path :status (:status r) :findings (:findings r) :detail (check-detail path new r)
                  :note (case (:status r)
                          :unreadable (str/replace (:note r) "this file does" (str path " does"))
                          :repaired (str path ": " (:note r)
                                         "\n(The command above ran before this fix; run it again if it loaded that file.)")
                          (:note r))}))]
    (if (seq notes)
      (-> result
          (update :text str "\n\n" (str/join "\n" (map :note notes)))
          (update :meta merge (cond-> {:check-status (mapv :status notes)
                                       :check-findings (vec (mapcat (fn [n] (map #(select-keys % [:type :tier :message :row]) (:findings n))) notes))}
                                (seq (keep :detail notes)) (assoc :check-detail (vec (keep :detail notes))))))
      result)))

(def jvm-guard-dir "/opt/clj-cache/formwork/guard")

(defn init
  "Config :init hook: primes the analysis cache (kept outside the workspace), snapshots the
   workspace and - unless :jvm-guard? is false - puts formwork's JVM guard on the worker's
   user-level classpath: every test run the agent starts, in whatever way, then has
   abbreviated failure reports and the stall watchdog (resources/formwork/guard/user.clj)."
  [opts]
  (fn [{:keys [ws worker] :as ctx}]
    (let [cache (str "/var/tmp/formwork-cache/agent" worker)
          project {:root (str ws) :cache-dir cache}]
      (when (:jvm-guard? opts true)
        (sb/user-deps! worker {:deps {'formwork/guard {:local/root jvm-guard-dir}}}))
      (fs/delete-tree cache)
      (fs/create-dirs cache)
      (when (:classpath? opts)
        (let [{:keys [exit out]} (sb/exec! {:worker worker :dir ws :cmd "clojure -Spath -A:test 2>/dev/null" :timeout-s 120})]
          (when (zero? exit)
            (lint/prime! project {:classpath (str/trim out) :source-paths []}))))
      (lint/prime! project)
      (assoc ctx :fw (merge {:project project :snapshot (atom (snapshot ws)) :pending (atom {})
                             :repair? true :lint? true :tiers #{:broken :suspicious}}
                            (dissoc opts :classpath? :jvm-guard?))))))

(def write-tool (assoc core/write-tool :handler (wrap-file-tool core/write-handler)))
(def edit-tool (assoc core/edit-tool :handler (wrap-file-tool core/edit-handler)))
(def bash-tool (assoc core/bash-tool :handler bash-handler))

(def tools [core/read-tool bash-tool edit-tool write-tool])
