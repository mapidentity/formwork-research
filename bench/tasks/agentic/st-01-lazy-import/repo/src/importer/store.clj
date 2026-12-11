(ns importer.store
  "A tiny in-memory user store: an atom holding a map of id -> user.")

(defn new-store
  "Creates an empty store."
  []
  (atom {}))

(defn save-user!
  "Saves `user` (a map with an :id) into `store`. Returns the user."
  [store user]
  (swap! store assoc (:id user) user)
  user)

(defn find-user
  "Returns the user with `id`, or nil."
  [store id]
  (get @store id))

(defn all-users
  "Returns all users, ordered by id."
  [store]
  (sort-by :id (vals @store)))
