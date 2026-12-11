# storefront

Order and fulfilment backend for a small web shop. Plain Clojure on the JVM; data in, data out.

## Namespaces (`src/shop/`)

- `util` – general helpers (`index-by`, `sum-by`, `deep-merge`, …)
- `money` – money arithmetic, parsing and formatting
- `config` – `resources/config.edn` (tax rates, shipping zones, opening stock) and lookups
- `catalog` – product catalog from `resources/catalog.edn`, lookup and search
- `cart` – carts and their lines
- `pricing` – discounts (multimethod `apply-discount`), tax, `quote-cart`
- `shipping` – zone rates, packing into parcels, delivery estimates
- `inventory` – stock behind the `StockStore` protocol
- `audit` – `AuditedStore`, a `StockStore` decorator that keeps an audit trail
- `schema` – malli schemas, validation and coercion
- `orders` – placing orders and the order state machine
- `events` – event log and projections
- `report` – sales reports and CSV export
- `http` – ring-style routes, handlers and middleware (no server)
- `macros` – `with-timing`, `when-let*`
- `system` – wires everything into the system map

## Tests

- All tests: `clojure -M:test`
- One namespace: `clojure -M:test -n shop.cart-test`

Tests live in `test/shop/`, one `<namespace>_test.clj` per source namespace; shared fixtures are in `shop.test-support`.

## Conventions

- Money is `{:amount <integer minor units> :currency :EUR}`; never use floating point for amounts.
- Functions are pure and take what they need (`config`, `catalog`, or the whole `system` map) as arguments.
  The only state is what `shop.system/new-system` creates: the stock store, the order atom and the event log.
- Errors are `ex-info` with a namespaced `:type` in the data (e.g. `:cart/unknown-sku`); `shop.http` maps them to status codes.
- Time and ids are injected through the system's `:clock` and `:id-fn`, so tests never depend on the wall clock.
- Public vars have docstrings. Keep `clj-kondo --lint src test` clean.
