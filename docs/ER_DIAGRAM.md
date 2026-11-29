# ElectroMart ER Diagram
Logical relationships for the 41-table baseline. See [database dictionary](DATABASE_DESIGN.md). Each child FK references parent id; nullable links have optional parent. Unique constraints may further restrict cardinality. Audit metadata links omitted for readability.

## Identity
```mermaid
erDiagram
users ||--o{ user_roles : user_id
roles ||--o{ user_roles : role_id
roles ||--o{ role_permissions : role_id
permissions ||--o{ role_permissions : permission_id
users ||--o{ refresh_tokens : user_id
refresh_tokens o|--o{ refresh_tokens : replaced_by_id
```

## Catalog
```mermaid
erDiagram
categories ||--o{ products : category_id
brands o|--o{ products : brand_id
units ||--o{ products : base_unit_id
tax_rates ||--o{ products : tax_rate_id
products ||--o{ product_units : product_id
units ||--o{ product_units : unit_id
product_units ||--o{ product_barcodes : product_unit_id
shops ||--o{ product_prices : shop_id
product_units ||--o{ product_prices : product_unit_id
```

## Inventory
```mermaid
erDiagram
shops ||--o{ stock_balances : shop_id
products ||--o{ stock_balances : product_id
shops ||--o{ stock_movements : shop_id
products ||--o{ stock_movements : product_id
purchase_items o|--o{ stock_movements : purchase_item_id
sale_items o|--o{ stock_movements : sale_item_id
purchase_return_items o|--o{ stock_movements : purchase_return_item_id
sale_return_items o|--o{ stock_movements : sale_return_item_id
stock_adjustment_items o|--o{ stock_movements : adjustment_item_id
shops ||--o{ stock_adjustments : shop_id
stock_adjustments ||--o{ stock_adjustment_items : adjustment_id
products ||--o{ stock_adjustment_items : product_id
```

## Purchases and sales
```mermaid
erDiagram
shops ||--o{ purchases : shop_id
suppliers ||--o{ purchases : supplier_id
purchases ||--o{ purchase_items : purchase_id
products ||--o{ purchase_items : product_id
units ||--o{ purchase_items : unit_id
purchases ||--o{ purchase_returns : purchase_id
purchase_returns ||--o{ purchase_return_items : return_id
purchase_items ||--o{ purchase_return_items : purchase_item_id
shops ||--o{ sales : shop_id
customers o|--o{ sales : customer_id
sales ||--o{ sale_items : sale_id
products ||--o{ sale_items : product_id
units ||--o{ sale_items : unit_id
sales ||--o{ sale_returns : sale_id
sale_returns ||--o{ sale_return_items : return_id
sale_items ||--o{ sale_return_items : sale_item_id
```

## Finance and system
```mermaid
erDiagram
shops ||--o{ payments : shop_id
payment_methods ||--o{ payments : method_id
customers o|--o{ payments : customer_id
suppliers o|--o{ payments : supplier_id
payments o|--o{ payments : reversal_of_id
payments ||--o{ payment_allocations : payment_id
sales o|--o{ payment_allocations : sale_id
purchases o|--o{ payment_allocations : purchase_id
sale_returns o|--o{ payment_allocations : sale_return_id
purchase_returns o|--o{ payment_allocations : purchase_return_id
shops ||--o{ expenses : shop_id
expense_categories ||--o{ expenses : category_id
payment_methods ||--o{ expenses : method_id
expenses o|--o{ expenses : reversal_of_id
sale_items ||--o{ warranties : sale_item_id
warranties ||--o{ warranty_claims : warranty_id
shops ||--o{ invoice_sequences : shop_id
shops ||--o{ shop_settings : shop_id
shops o|--o{ audit_logs : shop_id
users o|--o{ audit_logs : actor_id
shops ||--o{ idempotency_keys : shop_id
shops ||--o{ backup_history : shop_id
```

Payment allocations have exactly one target; stock movements exactly one source. These exclusive relationships require database checks and service validation. Offline synchronization is outside this baseline.
