# ElectroMart Product Pricing and Barcodes

This increment adds configured selling prices and barcode identifiers to the existing catalogue. It implements seven API operations and two Angular views: **Prices & barcodes** for a product, and **Barcode lookup**. The complete API inventory now has **103 operations: 39 implemented and 64 draft-denied**. Authentication and the 25 catalogue metadata operations retain their existing contracts.

## Working boundary

Each product uses its existing, immutable base unit. The server resolves that product's `product_units` row with factor `1.000000`; clients cannot choose a different unit, conversion, shop or actor. Prices are configured in INR for that base unit. Retail is required when setting a price; wholesale is an optional, independently configured tier. A product without a saved price has `currentPrice: null`. An explicitly saved zero price is valid and is distinct from an unconfigured price.

The price form requires an explicit **tax inclusive** or **tax exclusive** choice. This records the meaning of the entered selling amounts. It does not calculate tax, determine a legal tax rate, change the product's configured tax metadata, or calculate a checkout total. No relationship such as wholesale being less than retail is imposed. Billing, tax rounding, invoice snapshots and permitted checkout overrides remain future contracts.

Barcode lookup resolves an exact identifier to an active product's base unit and its current configured selling prices. Users can assign an existing identifier or request a generated internal identifier. The interface accepts typed input or a keyboard-style scanner's text followed by Enter. This increment does not render barcode graphics, print labels, access a camera, or certify scanner hardware. Purchase costs, stock quantities, extra unit conversions, purchases and billing remain outside this increment.

## Screens and roles

From **Products**, open **Prices & barcodes** for the selected product. The page shows its SKU, base unit, current retail/wholesale prices, tax basis and assigned barcode identifiers. Admin and Manager users with `products:write` may set prices, inspect price history, assign or generate identifiers, and deactivate an identifier. A change reason is required when setting prices or deactivating an identifier.

Cashier users with `products:read` may read the active product's configured selling prices and active barcode identifiers, and use **Barcode lookup**. They do not receive price-change reasons or actor details and cannot mutate prices or identifiers. No view or API in this increment exposes supplier prices, purchase costs, profit, password hashes or credential material.

The UI displays **Not configured** for absent prices and makes the optional wholesale state explicit. Money, IDs, versions and barcode values remain strings throughout the client. A save is sent once. A stale version requires reloading and reviewing the latest state. After an uncertain network result, close the form to reload the saved state. Further writes stay disabled until current details and the relevant barcode list or price history load successfully and the user explicitly confirms that review. Barcode recovery resets the status filter to All so a saved active identifier cannot be hidden by a previous Inactive filter; a failed recovery read keeps the actions disabled.

## API operations

All paths below are relative to `/api/v1`. Every operation requires bearer authentication and a current server-side permission check. Responses use the existing success/error envelopes with `Cache-Control: no-store`, `Pragma: no-cache` and a server-generated correlation ID. All successful operations return HTTP 200.

| Method and path | Permission and role | Result / behavior |
|---|---|---|
| `GET /products/{id}/selling-details` | `products:read`; Admin, Manager or Cashier | `SellingDetails` and product-version `ETag`. Admin/Manager may inspect inactive products; Cashier requires an active product and active references. |
| `PUT /products/{id}/prices` | `products:write`; Admin or Manager | Complete `PriceInput`; returns updated `SellingDetails` and `ETag`. Requires active product/references and `If-Match`. |
| `GET /products/{id}/prices/history` | `products:write`; Admin or Manager | Paginated `PriceRevision` records, newest ID first. Inactive products may be inspected. |
| `GET /products/{id}/barcodes` | `products:read`; Admin, Manager or Cashier | Paginated `BarcodeRecord` records, newest ID first. Admin/Manager may include inactive allocations. Cashier receives active allocations for an active product/references. |
| `POST /products/{id}/barcodes` | `products:write`; Admin or Manager | `BarcodeInput`; returns `BarcodeMutation` and product-version `ETag`. Requires active product/references and `If-Match`. |
| `POST /products/{id}/barcodes/{barcodeId}/deactivate` | `products:write`; Admin or Manager | Body `{reason}`; returns `BarcodeMutation` and `ETag`. Requires `If-Match`; permits cleanup on an inactive product. |
| `GET /barcodes/lookup?barcode=...` | `products:read`; Admin, Manager or Cashier | `BarcodeLookup` and product-version `ETag`. The barcode, product and references must be active for every role. |

History accepts only `page` and `size`; barcode lists additionally accept `active`. Page defaults to 0 and is limited to 0–10000; size defaults to 20 and is limited to 1–100. Each query parameter may occur at most once. Sorting is fixed to descending record ID. Unknown or duplicate parameters return 400. Lookup requires exactly one `barcode` query parameter; callers should use their HTTP client's query encoder.

For a barcode list, omitted `active` includes both states for Admin/Manager. Cashier requests with omitted or `active=true` enforce active-only filtering before counting and paging; explicit `active=false` returns 403. Inactive or missing products outside a reader's scope return 404. Lookup also returns 404 for an unknown or inactive identifier/product/reference, including for Admin and Manager.

## Exact inputs and projections

All JSON objects have explicit field allowlists. Unknown fields and wrong scalar types are rejected. IDs and versions are lossless decimal strings within the signed BIGINT range, matching the catalogue contract. They are never JSON numbers. Caller-supplied shop, unit, currency, actor, timestamps, IDs or versions are not accepted in write bodies.

### Prices

`PriceInput` requires all four properties:

```json
{
  "retailPrice": "125.5000",
  "wholesalePrice": null,
  "taxBasis": "EXCLUSIVE",
  "reason": "Initial selling price"
}
```

The example demonstrates the wire format; it is not a suggested shop price or tax policy. `taxBasis` is exactly `INCLUSIVE` or `EXCLUSIVE`. `wholesalePrice: null` means the wholesale tier is not configured; omitting it is invalid. An existing wholesale tier is cleared by explicitly sending null in a complete update. Retail cannot be null or removed through this API.

Amounts must match `(0|[1-9][0-9]{0,14})(\.[0-9]{1,4})?`, with a maximum of `999999999999999.9999`. They are nonnegative decimal strings with at most four fractional digits, no exponent, no leading zeros other than zero itself, and no whitespace or sign. Numeric JSON values are rejected. The database uses `DECIMAL(19,4)` and responses always contain exactly four fractional digits. Excess precision is rejected rather than rounded.

The reason is stripped of surrounding whitespace and must contain 1–255 Unicode code points, without control characters or malformed Unicode. It describes the change and is retained in history and audit. Every accepted price PUT appends a new immutable revision, even when its amounts equal the preceding revision. Its reason and actor explain that accepted change. Reusing the old product version fails with 409 and does not create another revision.

| Projection | Required fields |
|---|---|
| `SellingDetails` | `product` (existing safe Product DTO), `productUnitId`, `version`, `currency="INR"`, `currentPrice` |
| `PriceSnapshot` | `id`, `productVersion`, `retailPrice`, nullable `wholesalePrice`, `taxBasis`, `changedAt` |
| `PriceRevision` | All `PriceSnapshot` fields plus `reason`, `changedBy`, `changedByName` |

`SellingDetails.product.version` equals `SellingDetails.version`. `currentPrice` is null until the first saved revision, otherwise it is a `PriceSnapshot`. A snapshot's `productVersion` records the version assigned to that price change; a later metadata or barcode change can make the current product version greater. History actor IDs are strings, and timestamps are UTC ISO strings. `changedByName` is the current display name joined for the recorded actor; the revision retains the immutable actor ID. Public selling details omit the history reason and actor fields.

### Barcode identifiers

`BarcodeInput` requires both `mode` and `barcode`:

```json
{"mode":"MANUAL","barcode":"00123-Ab/7"}
```

```json
{"mode":"GENERATE","barcode":null}
```

Manual identifiers must match `[A-Za-z0-9][A-Za-z0-9._/-]{0,99}`. No trimming, case conversion, numeric conversion or symbology interpretation occurs. Case and leading zeros are meaningful. Whitespace, controls, unsupported punctuation, Unicode and empty input are rejected. Generated identifiers use `EM` followed by an uppercase UUID with its hyphens removed, for 34 ASCII characters. These are internal identifiers, not issued GTIN/GS1 numbers or a claim about a rendered barcode's symbology.

Uniqueness is global across assigned identifiers and remains reserved after deactivation. Assignment of an already-used identifier returns `409 DUPLICATE_BARCODE`; a rare generated collision also returns 409 without silently retrying the mutation. There is no reassignment, hard delete or reactivation endpoint. Correct a mistaken allocation by deactivating it and assigning a new identifier.

Deactivation requires a body containing only a valid `reason`, using the same text rules as price reasons. The allocation must belong to the product in the path; a mismatched or missing allocation returns 404. An already inactive allocation with the current product version returns 200 with its existing state and does not change the version or append another audit event. Its original deactivation reason remains unchanged.

| Projection | Required fields |
|---|---|
| `BarcodeRecord` | `id`, `barcode`, `generated`, `active`, `createdAt`, nullable `deactivatedAt` |
| `BarcodeMutation` | `version` (the resulting product version), `barcode` (`BarcodeRecord`) |
| `BarcodeLookup` | `barcode` (`BarcodeRecord`), `sellingDetails` (`SellingDetails`) |
| `TradePage<T>` | `items`, `page`, `size`, `totalElements`, `version` (the product version used for this page) |

Price-history and barcode lists contain at most 100 items per response. `totalElements` is a JavaScript-safe numeric integer; IDs and versions remain strings. No barcode response includes deactivation reasons, actor details or credentials.

## Concurrency, authorization and failures

Price saves, barcode assignments and barcode deactivation share the existing product version with metadata edits. A state-changing operation increments `products.version` and records the server-derived updater and UTC update time. `If-Match` must contain exactly one strong quoted decimal version, such as `"4"`. Missing returns `428 PRECONDITION_REQUIRED`; weak, wildcard, list, unquoted, malformed or overflowing values return `400 INVALID_REQUEST`; a stale value returns `409 VERSION_CONFLICT`. Version overflow is rejected. Barcode changes leave prices intact, and catalogue metadata changes preserve prices and barcode allocations.

The version is a write precondition, not a cache validator for joined master labels. Responses remain uncached and conditional GET is not implemented. List responses also carry the product-version ETag. Different page requests can see different committed product versions; clients must review refreshed state after a conflict instead of replaying a previous request automatically.

Trade services run in a 15-second `READ_COMMITTED` transaction. Fresh authentication joins that transaction and retains user/session shared locks. The service then takes the existing catalogue singleton fence: `FOR SHARE` for reads and `FOR UPDATE` for writes. Existing catalogue mutations use the same fence. This lock order keeps a returned product/version, selected base unit, references, current price and barcode scope coherent within each response. Session expiry is checked after waiting for the fence and again before transaction work returns; expiry rolls back a mutation.

Every route rejects `mustChangePassword=true`. Write and history routes require both current `products:write` and an Admin/Manager role. Server state determines shop, actor, session and base-unit identity. Active price/assignment writes require an active product, category, unit, tax rate and optional brand. Lookup applies those same active reference predicates to all readers. Deactivation intentionally allows inactive-product cleanup.

Revision/allocation changes, the product version and an allowlisted audit record commit together. Audit actions are `PRICE_SET`, `BARCODE_ASSIGN` and `BARCODE_DEACTIVATE`; before/after state, resulting version and applicable reason contain no costs or secrets. Failure to persist audit rolls back the entire mutation.

| HTTP status | Relevant behavior |
|---|---|
| 400 | `INVALID_REQUEST` for invalid DTO/query/ID/version; `INVALID_REFERENCE` for inactive references on a restricted write |
| 401 | Missing, expired, revoked or otherwise invalid current authentication |
| 403 | Missing capability, disallowed role, password-change restriction or Cashier `active=false` request |
| 404 | Missing or outside-scope product/allocation/lookup result |
| 409 | `VERSION_CONFLICT`, `DUPLICATE_BARCODE` or `RESOURCE_INACTIVE` |
| 413 / 415 | Body exceeds 32768 bytes / supplied body is not `application/json` |
| 428 | Missing product-version `If-Match` |
| 503 | `TRADE_STORE_UNAVAILABLE` or `AUTH_STORE_UNAVAILABLE`; database and SQL details are not disclosed |
| 500 | Unexpected failure, returned through the existing safe error envelope |

Only these exact implemented routes/methods are enabled. Bearer-only mutations use the catalogue's existing body boundary and CSRF exemption pattern. Cookie-credential authentication routes keep their separate CSRF/origin checks. The remaining 64 draft business operations stay denied even when their future permission names appear in a session.

## Persistence and upgrade

Flyway **V4** adds `product_prices` and `product_barcodes`. Applied V1–V3 migrations remain unchanged. No demo prices or barcode identifiers are seeded, and existing products, accounts and authentication keys are preserved.

`product_prices` is an append-only revision table keyed by shop, product-unit and product version, with an index supporting descending revision-ID reads. The current configured price is the highest revision ID for the authenticated shop and server-resolved base product unit. This concrete implementation replaces the older logical design's mutable per-tier current-price rows; a separate current-price table is not maintained. Retail, nullable wholesale and tax basis are stored together in one revision. Reasons, UTC creation time and creator identify the accepted change.

`product_barcodes` stores the immutable identifier/base-unit allocation with active/deactivation state. Its ASCII binary unique key preserves case-sensitive uniqueness, and database checks enforce the identifier grammar and consistent deactivation fields. Foreign keys bind allocations and revisions to valid product units and actors. Runtime grants allow price `INSERT` only, and barcode `INSERT`/`UPDATE`, in addition to existing SELECT access. The app receives no price `UPDATE`, price `DELETE`, barcode `DELETE`, broad schema-write or shop-write grant.

Use the matching [database upgrade instructions](../database/README.md) and [backend instructions](../backend/README.md): stop the local backend before applying the migration, run the migration with the existing migrator account, apply the narrow pricing grants with the database administrator, and restart in normal runtime mode. Do not recreate the database, bootstrap another Admin, replace signing keys or edit previously applied migrations. The migration and runtime accounts remain separate from the ElectroMart sign-in account.

## Verification boundary

The matching commit's [Backend CI](https://github.com/ravi10299/ElectroMart/actions/workflows/backend-ci.yml) and [Frontend CI](https://github.com/ravi10299/ElectroMart/actions/workflows/frontend-ci.yml) runs are the evidence for executed tests. Source and OpenAPI describe the implementation; their presence alone does not prove that a CI run passed or that the user's local database has been upgraded.

Acceptance covers exact decimal/string handling, nullable wholesale prices, immutable revisions, preserved barcode zeros/case, duplicate and deactivated identifiers, role/shop scope, active-reference lookup, optimistic conflicts, coherent read versions, revocation/expiry while waiting, atomic rollback and narrow database privileges. Frontend verification covers the same wire contract, one-shot writes, explicit conflict/uncertain-result recovery and role-appropriate views. Browser fixtures are isolated from the user's shop database. Real scanner hardware, barcode labels and tax/billing calculations require their own later acceptance work.
