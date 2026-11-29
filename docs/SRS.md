# ElectroMart — Software Requirements Specification
Version 1.0 | Business scope approved; technical targets proposed

## 1. Introduction
ElectroMart is an electrical shop management system for retail and wholesale operations, covering procurement, inventory, billing, payments and reporting.

## 2. Scope and objectives
Single shop initially, with future multi-branch extensibility. Support GST and non-GST billing where legally applicable, barcode generation and scanning, credit sales, A4 and thermal invoices, Hindi and English, online and offline operation, warranty tracking and multiple stock units. Reduce manual errors and maintain traceable stock and financial records.

## 3. Technology
Java, Spring Boot, Angular, MySQL, REST APIs, Git/GitHub. Maven and Spring Security with JWT are proposed implementation choices. Versions and hosting will be selected during architecture planning.

## 4. Roles and permissions
- ADMIN: all modules, user administration, configuration and audit review.
- MANAGER: products, categories, brands, inventory, suppliers, purchases, customers, sales, returns, expenses and reports; no unrestricted security administration.
- CASHIER: billing, customer lookup/creation and payment collection; no purchase-cost or administrative access by default.
Server-side authorization is mandatory. Refund approval, discount limits and manager access to financial reports require detailed policy confirmation.

## 5. Functional requirements
| ID | Module | Requirements |
|---|---|---|
| FR-01 | Authentication | Login, logout, role enforcement, account activation/deactivation and session expiry. |
| FR-02 | Dashboard | Show authorized sales, revenue, outstanding balances and low-stock summaries with date filters. |
| FR-03 | Products | Create, edit, search and deactivate SKUs; maintain barcode, HSN, tax rate, purchase/sale price, units and warranty terms. |
| FR-04 | Categories | Manage product categories; prevent removal of referenced categories. |
| FR-05 | Brands | Manage brands and associate them with products. |
| FR-06 | Inventory | Track stock receipts, issues, adjustments, reorder thresholds and movement history; prevent unauthorized negative stock. |
| FR-07 | Suppliers | Maintain contact, GSTIN where applicable, purchase history and payable balances. |
| FR-08 | Purchases | Record supplier invoices, quantities, taxes, costs and payments; posting increases stock atomically. |
| FR-09 | Customers | Maintain customer contact, GSTIN where applicable, purchase history and receivable balances. |
| FR-10 | Billing/POS | Scan/search products, select retail/wholesale prices, calculate discounts and applicable taxes, post invoice and print A4/thermal formats. |
| FR-11 | Sales | Search and filter posted sales, view invoice details and daily/monthly/yearly summaries. |
| FR-12 | Payments | Record cash, UPI, card, credit and partial/split payments; track outstanding balances and subsequent collections. |
| FR-13 | Returns | Reference original sale/purchase lines, enforce remaining returnable quantity, record refund/credit and stock disposition. |
| FR-14 | Expenses | Record categorized shop expenses with date, amount, payment method and reference. |
| FR-15 | Reports | Sales, purchases, stock, receivables, payables, expenses and estimated profit/loss; filter by date and export authorized results. |
| FR-16 | Settings | Shop identity, GSTIN, invoice numbering, language, printer configuration and tax settings. |
| FR-17 | Audit | Record actor, timestamp, action, entity and relevant changes for sensitive operations; restrict audit modification. |

## 6. Business rules
- Unique SKU and barcode where assigned; referenced products are deactivated rather than deleted.
- Maintain base stock units with product-specific conversion factors for piece, box, meter, roll and packet; support fractional quantities where applicable.
- Store money and quantities using appropriate decimal precision; define rounding and tax calculation policy before implementation.
- GST invoices must use applicable HSN, rates, place-of-supply and CGST/SGST or IGST rules; non-GST documents must not be used to bypass statutory obligations. Validate invoice formats and tax rules with the shop's accountant.
- Posted invoices retain historical prices, tax rates and discounts; corrections use controlled reversal/return workflows, not silent edits.
- Stock movements and financial postings must be transactional and traceable; duplicate submissions must not create duplicate invoices or payments.
- Credit balance derives from posted invoices, receipts, credits and reversals; distinguish payment status from invoice status.
- Returns cannot exceed eligible original quantities; damaged goods are not automatically returned to sellable stock.
- Warranty records link product, sale date, applicable duration and claim history; serial numbers supported when relevant.
- Profit reports must disclose costing method and exclusions; they are operational estimates until accounting policy is validated.

## 7. Workflows
Purchase: supplier selection → draft invoice → validate quantities/cost/tax → post → stock receipt and payable/payment.
Sale: select customer if required → scan items → calculate prices/tax → validate stock → record payment or credit → post invoice and stock issue → print.
Return: select original invoice → validate eligibility → approve where required → post refund/credit and inventory disposition.
Credit collection: select customer → allocate receipt to outstanding invoices → post → update balances.
Stock adjustment: record reason and quantity → authorized approval → post movement and audit record.

## 8. Non-functional requirements
Proposed targets, to validate against actual shop hardware and workload:
- Common online operations p95 under 2 seconds under agreed normal load, excluding external services and printing.
- Responsive desktop/tablet POS; keyboard-friendly scanning and accessible form labels, errors and contrast.
- Hindi/English interface with Unicode storage and locale-aware formatting.
- Reliable transactional persistence, structured error handling, monitoring and recovery procedures.
- Daily encrypted backups; proposed RPO 24 hours and RTO 4 hours, subject to business approval and restore testing.
- Maintainable modular code, automated tests, documented APIs and repeatable builds.

## 9. Security
Hash passwords using a suitable adaptive password hashing algorithm such as BCrypt. Use HTTPS in network deployments, short-lived access tokens and securely managed refresh/session credentials if JWT is adopted. Enforce role checks on APIs, validate input, use parameterized database access, restrict CORS, rate-limit authentication and avoid logging credentials or tokens. Keep secrets outside Git; apply least-privilege database access. Protect customer data, backups and audit logs; define retention and access policies.

## 10. Database requirements
MySQL with migrations, foreign keys, unique constraints, indexes, decimal monetary fields and transactional posting. Candidate entities: users, roles, shops, categories, brands, products, units, product_units, barcodes, suppliers, customers, purchases, purchase_items, sales, sale_items, stock_movements, payments, payment_allocations, returns, return_items, expenses, warranties, settings, audit_logs and sync metadata. Final schema and costing method are architecture/design deliverables.

## 11. API requirements
Versioned REST endpoints (proposed /api/v1) for auth, products, categories, brands, inventory, suppliers, purchases, customers, sales, payments, returns, expenses, reports, settings and audit. Use JSON, consistent validation errors, pagination/filtering, appropriate HTTP status codes and idempotency for posting operations. Document with OpenAPI. Never trust client-calculated totals without server validation.

## 12. UI/UX
Login, dashboard, module navigation, searchable tables, product forms, POS with barcode input, invoice preview, payment dialogs, return forms and report filters. Show clear loading, validation, offline and sync states. Provide A4 and thermal print layouts; exact printer widths and hardware integration require testing.

## 13. Online/offline requirements
Offline mode must support agreed core POS operations without internet; preserve queued transactions durably and synchronize when connectivity returns. Prevent duplicate posting using stable transaction IDs. Define conflict handling for stock, prices, invoice numbering and payments; expose unresolved conflicts to authorized users. Offline authorization, local data protection, supported devices and whether offline means local server or disconnected clients are architecture decisions. Do not silently overwrite transactions or promise global real-time stock while disconnected.

## 14. Testing
Unit tests for tax, discounts, unit conversion, stock and payment calculations; integration tests with MySQL for posting and rollback; API authorization tests; end-to-end purchase, sale, return and credit workflows; barcode/printer and bilingual UI tests; offline/reconnect, duplicate submission and conflict tests; backup/restore and security tests. Conduct shop-owner acceptance testing before production.

## 15. Deployment
Separate development, test and production configuration. Use environment-managed secrets, database migrations, HTTPS where networked, backup schedules, health checks and rollback procedures. Document Windows/local shop installation and online hosting after architecture selection. Hardware and hosting choices remain open.

## 16. Acceptance criteria
- Authorized users can complete each of the 17 module workflows; unauthorized requests are rejected.
- Posting purchases/sales/returns updates stock and balances correctly and atomically; repeated requests do not duplicate records.
- Retail/wholesale prices, unit conversion, applicable tax and discounts produce verified invoice totals.
- Cash/UPI/card/credit and partial payments reconcile to invoice balances.
- Barcode scanning and A4/thermal printing work on agreed hardware.
- Hindi/English interfaces and warranty records are usable.
- Agreed offline POS workflows survive restart and reconnect without lost or duplicate transactions; conflicts are visible.
- Reports reconcile with underlying transactions; audit entries and backup restoration are verified.

## 17. Future enhancements and open decisions
Multi-branch stock transfers, e-commerce integration and advanced analytics are future scope. Confirm costing method, GST registration and invoice rules, discount/refund approval, offline architecture, printer models, retention, performance workload and deployment environment before implementation. No implementation is implied by approval of this SRS.
