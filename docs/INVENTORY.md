# ElectroMart Inventory — physical stock counts

This is the first physical stock-control increment, **not** a complete purchasing or billing module. Existing catalogue prices/barcodes remain independent.

## Shop workflow

1. Sign in as Admin or Manager. Open **Inventory** and search for a product.
2. **No stock recorded** means no opening count or goods receipt has created a balance. The separate `counted` flag reports whether a physical verification has been posted.
3. Click **View / count**, enter the **total physical quantity currently present** in that product's base unit, not the difference. PCS/BOX require whole numbers; MTR can be fractional to six places.
4. Enter an explicit reason (opening stock, verification, discrepancy) and post the count once. The server computes the difference, records an immutable count receipt, writes a movement if the difference is nonzero, and audits the actor and timestamp.
5. Review the resulting balance and movement history. Cashiers can read active product balances and movement quantities, but cannot post or see internal count reasons or supplier receipt references.

For example: initially not counted, first count 25 PCS -> +25 movement. Later physical count 23 PCS -> -2 movement. These are corrections from observed physical quantities **not** supplier purchases or customer sales; investigate shortages rather than interpreting them as revenue.

## API

All URLs relative to `/api/v1`, all require currently valid JWT and server authorization:

| Method | Path | Scope |
| --- | --- | --- |
| GET | `/inventory/balances?page=0&size=20&search=wire` | `inventory:read`; shop-scoped, paginated product balance list, including `counted` boolean |
| GET | `/inventory/movements?productId=1&page=0&size=20` | `inventory:read`; immutable signed movement history, Cashier reason redacted |
| POST | `/inventory/adjustments` | `inventory:adjust` and Admin/Manager; physically counted absolute stock |

POST requires the headers `If-Match: "0"` for an uncounted product or current balance version, and `Idempotency-Key: <UUID>`. The body contains exactly `{"productId":"1","countedQuantity":"23","reason":"Physical count"}`; all IDs, quantities and versions are decimal strings. The response is a `CountResult` with `adjustmentId`, `productId`, `beforeQuantity`, `afterQuantity`, `delta`, `balanceVersion`, `postedAt`, `replayed`, and an ETag of the new balance version. Quantities are exactly six decimal places. No currency or cost is inferred.

The same key+actor+payload+original version is safely replayed without another movement. Reusing a key with changed values is `409 IDEMPOTENCY_CONFLICT`; a stale stock version is `409 VERSION_CONFLICT`. Unknown network outcomes must not be blindly resubmitted; the UI reloads the balance and history, requires explicit review, then permits a new count.

## Persistence and permissions

V6 now extends the V5 movement table to link supplier goods receipt lines. Read-only inventory movement projections distinguish `sourceType: "PHYSICAL_COUNT"` and `"GOODS_RECEIPT"`, with nullable `adjustmentId` and `receiptLineId` respectively. A supplier receipt increases stock without a physical count; `recorded` indicates that a balance exists, while `counted` is true only after an actual physical count. See [supplier receiving](SUPPLIERS_AND_RECEIVING.md).

Flyway **V5** creates `stock_balances`, `stock_adjustments`, and `stock_movements` without seeding quantities or modifying V1–V4. A single shop+product balance is stored with quantity and version. Each physical count is recorded, even when it doesn't change quantity; only nonzero deltas produce movements. Product active references, Admin/Manager write permission, current authentication and immutable reason are validated. A shared catalogue coordination lock serializes count posting with product deactivation and pricing changes. Count, balance, movement and audit entries commit atomically.

Runtime grants are `INSERT, UPDATE` on balances and `INSERT` only on the two append-only tables. Existing schema SELECT grants apply. No UPDATE/DELETE ledger permissions, no cost, no direct stock writes outside audited counts. Supplier goods receipts (V6) now contribute positive stock movements. Sales, returns, stock valuation, low-stock alerts, extra unit conversion, disconnected POS and printer workflows remain separate future milestones.

## Windows upgrade

Follow [development setup](DEVELOPMENT_SETUP.md#continue-after-pricing-and-barcodes-are-working) once the matching commit's CI has passed. Stop servers; pull main; run Flyway V5 using existing DB accounts; apply `source database/enable-inventory-local.sql;` as MySQL root from the repository root; restart backend and frontend. Preserve existing Admin and JWT signing keys. Validate actual counts on local shop data before use.
