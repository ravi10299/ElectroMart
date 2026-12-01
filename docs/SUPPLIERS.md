# ElectroMart Supplier Directory (Flyway V6)

**Implemented:** supplier list, details, create, edit, deactivate, filter and search. This is the first procurement foundation, **not** purchase posting, supplier payment, payable calculation or GST invoice processing.

## Shop-owner workflow

Open **Suppliers** in the shop navigation, then **Add supplier**. Give the distributor/wholesaler's name, optional phone number, optional 15-character GSTIN, and optional address. Names must be unique within the shop even if the old supplier has been deactivated. A GSTIN, if entered, must have the standard structural pattern, but **format validation does not establish registration or tax status**; verify independently. Supplier form does not set purchase quantities, prices, balance, payment terms or stock.

Search by supplier name, phone or GSTIN. Review active and inactive rows. Admin/Manager can change a supplier using versioned update; concurrent edits return a conflict and require reload. Deactivation retains the record and disallows further edits; a deactivated supplier will not be eligible for future new purchase drafts. There is no reactivation or deletion in this milestone.

Cashier cannot read or change supplier contact, GSTIN or purchasing records. Admin/Manager actions are checked in both route security and transactional service authentication.

## API (base URL `/api/v1`)

| Operation | Permission | Request / response |
| --- | --- | --- |
| GET `/suppliers?page=0&size=20&search=...&active=true` | `suppliers:read` and ADMIN/MANAGER | `{items,page,size,totalElements}` |
| GET `/suppliers/{id}` | same | Supplier record with `ETag` |
| POST `/suppliers` | `suppliers:write` and ADMIN/MANAGER | Create supplier |
| PUT `/suppliers/{id}` | same + `If-Match: "0"` | Update from exact current version |
| POST `/suppliers/{id}/deactivate` | same + `If-Match` | Soft deactivate |

Write body for create/update must be exactly the following four keys:

```json
{
  "name": "Shree Electricals",
  "phone": "+91 90000 00000",
  "gstin": null,
  "address": "Varanasi"
}
```

Optional phone/GSTIN/address fields must be included as `null` or a valid string. GSTIN, when supplied, is normalised to uppercase. Empty optional strings become `null`. Names (max 200 Unicode code points) and addresses (max 500) are trimmed; control characters and invalid Unicode are rejected. Phone accepts common punctuation, max 30 ASCII characters and at least 6 digits. GSTIN accepts structural pattern `[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][0-9A-Z]Z[0-9A-Z]`. Supplier IDs and versions are lossless decimal strings. Results include `id,name,phone,gstin,address,active,version` with no shop ID, actor IDs, audit internals, credentials or cost data.

Responses retain the global `success/message/data/timestamp` envelope, no-store and correlation headers. Missing record returns 404, duplicate name/GSTIN (including inactive) 409 `DUPLICATE_SUPPLIER`, stale version 409 `VERSION_CONFLICT`, missing version 428 and invalid body/query 400. Only 5 routes are live; all other purchasing/payment business endpoints still deny by default. Search is capped at 100 characters; paginated size defaults to 20 and max 100.

## Database and reliability

V6 creates `suppliers` scoped by `shop_id` (schema preparation for future branches; this release supports one shop only) with unique (shop,name) and (shop,gstin) indexes, foreign keys, active status, version, actor/timestamps and no seeded suppliers. Runtime user receives INSERT/UPDATE on suppliers only, not DELETE. Current-session authentication, permission, scoped reads/writes and a shared coordination lock run within transactions. Mutations and sanitized audit entries commit atomically. The audit summary deliberately does not duplicate contact numbers, addresses or GSTIN. No credentials, default suppliers or historic records are modified.

The frontend submits each mutation once. If the response is missing, the editor blocks retry and asks the user to inspect the latest supplier list before another action. For update conflicts, **Reload latest** replaces unsaved edits. This module does not implement purchase histories/payables yet; those will be derived from posted purchase documents once that business workflow exists.

## Windows upgrade after existing ElectroMart setup

Follow [development setup](DEVELOPMENT_SETUP.md#continue-after-inventory-or-pricing-is-working). Stop backend and Angular, pull the tested `main`, run Flyway migration with saved database account credentials, apply the supplier grant as local MySQL root **after V6** and start both servers. If V4 or V5 grants were not applied locally, apply those grant scripts as well. Do **not** reset the shop database, re-bootstrap Admin, regenerate signing keys or paste any password into chat.
