# storefront base — notes for task authors (never copied into a workspace)

Base: `/workspace/bench/tasks/_bases/storefront` (15 `shop.*` namespaces, 1,514 LOC src, 1,096 LOC
tests, 76 tests / 374 assertions, kondo-clean, deps: clojure 1.12.3, malli 0.20.4, data.json 2.5.2).
`AGENTS.md` in the base lists the namespaces and conventions. Do not change the base; a task changes
its starting state through its own `repo/` overlay.

## Hooks left in the base for task themes

- **(a) money rounding/allocation:** `src/shop/money.clj`, `round-half-up` (reached through
  `multiply`/`percentage`) and `allocate` (largest remainder, earlier index wins ties, negative
  amounts mirrored). Unpinned by visible tests: negative amounts and tie-break order. Totals asserted
  in pricing, orders and http tests still catch gross errors.
- **(b) new discount type:** `src/shop/pricing.clj`, `defmulti apply-discount`. Also needs a branch in
  `schema.clj` `Discount`, or http coercion rejects the new type.
- **(c) rename `index-by`:** defined at `src/shop/util.clj`, six call sites in six namespaces: via the
  `util/` alias in catalog, pricing, events, orders, http; via `:refer` in report. Also `util_test.clj`
  and `AGENTS.md`.
- **(d) non-atomic reservation:** `src/shop/inventory.clj`. `reserve-all!` (rollback loop) is pinned
  by inventory_test and orders_test. `MemoryStore` `reserve!` uses `swap-vals!`; a check-then-act
  rewrite races, and no visible test is concurrent.
- **(e) lazy-seq/with-open:** `src/shop/report.clj`, `write-csv!` runs an eager `reduce` over the lazy
  `csv-lines` inside `with-open`. Pinned by report_test `write-csv-test`.
- **(f) StockStore decorator:** `src/shop/inventory.clj`, protocol `StockStore` (available, reserve!,
  release!, snapshot). Inject through `system/new-system {:store …}`; `shortages` and `reserve-all!`
  are protocol-generic.
- **(g) coupon codes end-to-end:** `resources/config.edn` (a coupon table), `schema.clj`
  (`QuoteBody`, `OrderBody`, `OrderRequest`), `pricing.clj` (`quote-cart` options), `orders.clj`
  (`place-order`), `http.clj` (`handle :cart/quote` and `:orders/place`, `error-statuses`).
- **(h) data-shape bug surfacing in http:** `src/shop/http.clj`, `search-criteria` builds `:tags` as a
  set, which `catalog/search` calls as a function. A vector there throws and turns
  `GET /products?tags=…` into a 500; no visible test sends `tags` over http. Alternative:
  `orders.clj` `on-transition [:paid :ship]` stores `:shipped-at` as an Instant, consumed by
  `shipping/estimate-delivery` through http `present-order`.
- **(i) extract duplicated logic:** the `reduce` with `(update m k (fnil + 0) v)` tally appears in
  `report.clj` `sales-by-category` and `daily-revenue`, and `events.clj` `project :order/placed`.
  Second candidate: the zone lookup-or-throw repeated in `shipping.clj` `rate` and `estimate-delivery`.
- **(j) malli schema change:** `src/shop/schema.clj`, `Customer` or `OrderBody`/`OrderRequest`
  (`:region` is any keyword today); exercised by http_test and orders_test.
- **(k) macro hygiene/double evaluation:** `src/shop/macros.clj`, `with-timing` (only caller is
  `http/wrap-timing`). Visible tests bind the clock to a symbol first. Unpinned: double evaluation of
  the clock expression, capture of locals named `start` or `result`. `when-let*` is the second macro.
- **(l) write tests for shipping:** `src/shop/shipping.clj`, 112 lines, six public functions.
  Boundaries: rate tiers, free-shipping threshold, parcel packing, weekends, time zone.
- **(m) require plus set logic:** `src/shop/catalog.clj`, `search`, the `:tags` criterion is any-of via
  `some`; `clojure.set` is not required there yet. Caller is `http.clj` `search-criteria`.
- **(n) deepest nesting:** `src/shop/orders.clj`, `place-order`: the `:order/lines` entry of the event
  map passed to `events/append!` is about ten levels deep.
- **(o) EDN config change plus code:** `resources/config.edn` `:shipping`
  (`:free-shipping-threshold`, zones' `:rates`/`:regions`/`:transit-days`). Readers are
  `shipping.clj` `cost`/`rate` and `config.clj` `zone-for-region`.
- **(p) simplify a convoluted function:** nothing in the base is convoluted on purpose. Swap-in
  targets (pure, tested, non-trivial): `money.clj` `allocate`, `http.clj` `match-path` (private,
  tested through `match-route`), `shipping.clj` `add-business-days`, `report.clj` `top-products`.

## Reference numbers (cart `{"TSHIRT-M" 2 "BOOK-CLJ" 1}`)

| Case | Subtotal | Discount | Net totals (book / shirts) | Tax | Shipping | Total |
|---|---|---|---|---|---|---|
| `:nl` | 7997 | 0 | 3999 / 3998 | 1200 | 495 | 9692 |
| `:nl`, 10% off | 7997 | 800 | 3599 / 3598 | 1080 | 495 | 8772 |
| `:de`, 10% off | 7997 | 800 | 3599 / 3598 | 936 | 895 | 9028 |
