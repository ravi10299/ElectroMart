# ElectroMart storefront foundation (Flyway V7)

Status: **Phase 2 backend implemented on feature branch; verify CI before merging**. This extends the existing staff catalogue; it is **not** checkout, product-upload infrastructure, or a finished customer website.

## Functionality

- A staff Admin/Manager can create a **draft** product listing with human-readable slug, short/long descriptions, featured flag, and up to eight approved local image metadata references.
- A staff Admin/Manager can update a listing using `If-Match` and explicitly publish or unpublish it. Publishing requires an active product with active catalogue dependencies, a current retail price for that shop/base unit and at least one image reference.
- Anonymous visitors can read **only published**, active products with configured current retail prices; the server never returns unpublished data, wholesale prices, purchase costs, internal stock quantities, audit actors or staff permissions.
- The public response reports availability: `UNKNOWN` if the product has never had a counted stock balance, `OUT_OF_STOCK` if the known balance is zero, `IN_STOCK` if it is positive. **Availability is informational; checkout is not supported and stock is not reserved.**
- Product images are **metadata paths only**. There is no upload endpoint, image resizing, filesystem/object-storage integration or public static image serving in this increment. URLs under `/product-images/...` must be provisioned through a separate trusted asset pipeline before photographs can actually load. Do not claim otherwise.

## Exact endpoints (base `/api/v1`)

| Method | Route | Access | Behavior |
|---|---|---|---|
| GET | `/storefront/categories` | Public | Categories with at least one eligible published listing and product counts |
| GET | `/storefront/products?page=0&size=20&q=&categoryId=` | Public | Paged published cards; `size` between 1 and 30 |
| GET | `/storefront/products/{slug}` | Public | Published item and approved image metadata |
| GET | `/storefront/manage/listings/{id}` | Admin/Manager with `products:write` | Draft/published metadata, version, images |
| POST | `/storefront/manage/listings` | Admin/Manager with `products:write` | Create unpublished listing |
| PUT | `/storefront/manage/listings/{id}` | Admin/Manager with `products:write` + `If-Match` | Atomically replace metadata and ordered image references; publish/unpublish |

All responses use the existing `{success,message,data,timestamp}` envelope and `Cache-Control: no-store`. HTTP failures use the shared error envelope and correlation ID. IDs, list versions and retail monetary values are **JSON strings**; monetary amounts are never JS floats.

### Create an unpublished listing

```http
POST /api/v1/storefront/manage/listings
Authorization: Bearer <STAFF_ACCESS_JWT>
Content-Type: application/json
```

```json
{
  "productId": "123",
  "slug": "demo-phone",
  "shortDescription": "Demo phone details",
  "description": "A short summary of product specifications.",
  "featured": false,
  "images": [
    {"assetPath": "/product-images/demo-phone/front.webp", "altText": "Front of demo phone"}
  ]
}
```

The new record starts with `published:false`, `version:"0"`, and HTTP `ETag: "0"`. A duplicate product, slug or image is a `409 LISTING_CONFLICT`.

### Publish a listing after the price has been configured

```http
PUT /api/v1/storefront/manage/listings/456
Authorization: Bearer <STAFF_ACCESS_JWT>
If-Match: "0"
Content-Type: application/json
```

```json
{
  "slug": "demo-phone",
  "shortDescription": "Demo phone details",
  "description": "A short summary of product specifications.",
  "featured": true,
  "published": true,
  "images": [
    {"assetPath": "/product-images/demo-phone/front.webp", "altText": "Front of demo phone"}
  ]
}
```

The server checks current staff permissions in the same transaction as the mutation and audit. `If-Match` protects against stale edits. The `catalog_write_lock` coordinates with existing product/category/price mutations; listing metadata and image replacement either commit together or roll back together.

**Input protections:** exact allowed JSON fields, strictly parsed positive product/listing IDs, lowercase hyphenated slugs, bounded description lengths, valid Unicode without control characters, max eight unique same-origin asset paths, bounded request bodies and strictly parsed public query parameters. Asset paths alone do not prove that the underlying file exists or is safe—asset ingestion remains pending.

## How to upgrade existing Windows installation

Keep all V1–V6 migrations, Admin credentials, products, signing keys and shop data unchanged.

1. Stop the existing backend. Fetch and check out the reviewed feature branch **only after it passes CI**.
2. From `backend`, apply the V7 migration with the existing masked prompts:

```powershell
.\scripts\start-local.ps1 -Mode migrate
```

3. With the database administrator (not the application account), from the repository root:

```sql
source database/enable-storefront-local.sql;
```

4. Start the backend with the existing Angular origin:

```powershell
.\scripts\start-local.ps1 -BrowserOrigin 'http://localhost:4200'
```

5. Use the existing staff login to obtain a bearer token before exercising management endpoints. Public GETs need no token.

**Do not** re-bootstrap the Admin, drop the database, rewrite old migrations, apply the local `electromart_db` grants to another schema, or enable unrestricted uploads/CORS. Production requires a separately verified, trusted same-origin HTTPS deployment.

## Tests and limits

`backend/src/test/java/com/electromart/storefront/StorefrontValidationTest.java` checks input validation. `backend/src/test/java/com/electromart/StorefrontFlowIT.java` exercises real HTTP and disposable MySQL publication, staff authorization, version conflicts, public data projections and invalid input. Backend CI grants only narrowly scoped insert/update listing and insert/delete image permissions.

```powershell
cd backend
mvn clean verify
# Only with disposable electromart_test DB and explicit test credentials:
mvn -Pmysql-it clean verify
```

**Not yet built:** image uploads/storage/serving, public Angular product pages, admin publishing UI, customer identity, shopping carts, wishlist, order checkout, payment gateway and payment reconciliation. Those require independent reviewed changes.

Next: trusted image ingestion and admin publishing controls, then public Angular home/product listing pages.
