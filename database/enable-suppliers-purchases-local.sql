-- Apply with MySQL root AFTER Flyway V6, while the backend server is stopped.
-- Existing database, first Admin, signing keys, accounts and stock are preserved.
GRANT INSERT, UPDATE ON electromart_db.suppliers TO 'electromart_app'@'localhost';
GRANT INSERT ON electromart_db.goods_receipts TO 'electromart_app'@'localhost';
GRANT INSERT ON electromart_db.goods_receipt_lines TO 'electromart_app'@'localhost';

-- Goods receiving also requires existing V5 grants for stock_balances and stock_movements.
-- No runtime UPDATE/DELETE on receipts, receipt lines, stock movements, audit or posted records.
-- No financial invoice, payable, GST or payment mutations are granted.
