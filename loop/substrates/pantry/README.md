# pantry

The kitchen's inventory: what is in the pantry, what is low, what to reorder, and a morning
digest.

```sh
clojure -M:dev:nrepl          # REPL server; then, in it:
(start!)                      # http://127.0.0.1:8090, and reload on save
clojure -M:test               # the tests
```

Pages: `/` (items, low ones marked), `/order` (what to reorder, with costs), `/digest`.
Kitchen actions: `POST /use?id=eggs&qty=2`, `POST /deliver?id=milk&qty=6`.
Settings: `resources/config.edn`; a profile (`PANTRY_PROFILE=shop`) adds
`resources/profiles/shop.edn` on top.
