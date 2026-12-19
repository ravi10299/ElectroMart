// ElectroMart Phase 29 | Node.js 22+ | No npm install
// In an interactive terminal: node .\ElectroMart-Check.mjs SHOP_ADMIN
// Use a DEV session only. Never put the token in the command, code or log.
import { createInterface } from 'node:readline/promises';
import { Writable } from 'node:stream';
import { pathToFileURL } from 'node:url';

const base = 'http://localhost:8080/api/v1';
const roles = ['SHOP_ADMIN', 'MANAGER', 'ACCOUNTANT', 'CASHIER', 'STAFF'];

function paise(value) {
  if (!['number', 'string'].includes(typeof value) || !/^-?\d+(\.\d{1,2})?$/.test(String(value))) {
    throw new Error('Invalid money field');
  }
  const result = Math.round(Number(value) * 100);
  if (!Number.isSafeInteger(result)) throw new Error('Amount too large');
  return result;
}

function checkLedger({ bills, receipts }) {
  if (!Array.isArray(bills) || !Array.isArray(receipts)) return false;
  const remaining = new Map();
  for (const b of bills) {
    const total = paise(b.total), prior = paise(b.prior);
    if (!Number.isSafeInteger(b.id) || remaining.has(b.id) || prior < 0 || prior > total || total <= 0) return false;
    remaining.set(b.id, total - prior);
  }
  const seen = new Set();
  for (const r of [...receipts].sort((a, b) => a.id - b.id)) {
    if (!Number.isSafeInteger(r.id) || seen.has(r.id) || !remaining.has(r.invoiceId)) return false;
    seen.add(r.id);
    const amount = paise(r.amount), balance = remaining.get(r.invoiceId) - amount;
    if (amount <= 0 || balance < 0 || paise(r.balance) !== balance) return false;
    remaining.set(r.invoiceId, balance);
  }
  return bills.every(b => remaining.get(b.id) === paise(b.due)
    && paise(b.total) - paise(b.paid) === paise(b.due));
}

function checkMonthly(report, month) {
  const daily = report.sheets.find(s => s.title === 'Daily sales').rows;
  const monthly = report.sheets.find(s => s.title === 'Monthly sales').rows;
  if (!daily.length) return monthly.length === 0 && paise(report.net) === 0;
  if (monthly.length !== 1 || monthly[0][0] !== month || monthly[0].length !== 7) return false;
  if (!daily.every(r => r.length === 7 && r[0].startsWith(month + '-'))) return false;
  for (let i = 1; i <= 6; i++) {
    if (daily.reduce((sum, r) => sum + paise(r[i]), 0) !== paise(monthly[0][i])) return false;
  }
  return paise(monthly[0][4]) === paise(report.net);
}

export async function run(role, token, request = fetch, log = console.log) {
  if (!roles.includes(role) || !token || /\s/.test(token)) throw new Error('Check role and token');
  const finance = ['SHOP_ADMIN', 'MANAGER', 'ACCOUNTANT'].includes(role);
  const supplier = ['SHOP_ADMIN', 'ACCOUNTANT'].includes(role);
  let passed = 0, failed = 0;
  function check(name, test) {
    let ok = false;
    try { ok = Boolean(test()); } catch { ok = false; }
    if (ok) passed++; else failed++;
    log((ok ? 'PASS  ' : 'FAIL  ') + name);
  }

  async function get(name, path, allowed) {
    let response;
    try {
      response = await request(base + path, {
        method: 'GET', redirect: 'error', signal: AbortSignal.timeout(15000),
        headers: { Accept: 'application/json', Authorization: 'Bearer ' + token }
      });
    } catch {
      check(name + ' | check localhost:8080, timeout or redirect', () => false);
      return;
    }
    const expected = allowed ? 200 : 403;
    const label = name + ' | HTTP ' + response.status + ' (expected ' + expected + ')';
    if (!allowed || response.status !== 200) {
      check(label, () => response.status === expected);
      await response.body?.cancel();
      return;
    }
    const body = await response.json().catch(() => null);
    const valid = body?.success === true && body.data !== null
      && typeof body.data === 'object' && !Array.isArray(body.data);
    check(label + ' with JSON data', () => valid);
    if (valid) return body.data;
  }

  const d = await get('Dashboard', '/dashboard', finance);
  const ist = new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Kolkata' }).format(new Date());
  const day = typeof d?.asOf === 'string' && /^\d{4}-\d{2}-\d{2}T/.test(d.asOf)
    ? d.asOf.slice(0, 10) : ist;
  const month = day.slice(0, 7), start = month + '-01';
  const today = await get('Today report', '/reports?from=' + day + '&to=' + day, finance);
  const m = finance ? await get('Month report', '/reports?from=' + start + '&to=' + day, true) : null;
  const exp = await get('Expenses', '/expenses?month=' + start, finance);
  const badge = await get('Badge', '/notifications?summary=true', finance);
  const feed = await get('Notifications', '/notifications?summary=false', finance);
  const book = await get('Supplier ledger', '/supplier-payments', supplier);

  if (d) check('Six months on dashboard', () => d.asOf.startsWith(day + 'T')
    && d.trend.length === 6 && d.trend.at(-1).month === month);
  if (d && today) {
    check('Today sales after returns', () => today.from === day && today.to === day
      && paise(d.todaySales) === paise(today.net)
      && paise(today.net) === paise(today.sales) - paise(today.returns));
    check('Today profit', () => paise(d.todayProfit) === paise(today.profit));
    check('Outstanding credit', () => paise(d.counts.due) === paise(today.outstanding));
  }
  if (m) check('Daily rows vs month totals', () => m.from === start && m.to === day && checkMonthly(m, month));
  if (d && m) {
    check('Month revenue excluding GST', () => paise(d.monthRevenue) ===
      paise(m.sheets[0].rows.find(r => r[0] === 'Net sales excluding GST')[1]));
    check('Month sales and expenses', () => paise(d.trend.at(-1).sales) === paise(m.net)
      && paise(d.trend.at(-1).expenses) === paise(m.expenses));
  }
  if (exp && m) check('Active expenses only', () => paise(exp.total) === paise(m.expenses)
    && exp.rows.filter(r => r.voidReason == null).reduce((sum, r) => sum + paise(r.amount), 0) === paise(exp.total));
  if (badge && feed) {
    check('Unread badge vs list', () => Array.isArray(badge.items) && badge.items.length === 0
      && badge.unread === feed.unread && feed.items.every(i => typeof i.seen === 'boolean')
      && feed.items.filter(i => !i.seen).length === feed.unread);
    if (role === 'ACCOUNTANT') check('Accountant sees dues only', () => feed.items.every(i => i.kind === 'DUE'));
  }
  if (book) check('Invoice, payment and receipt balances', () => checkLedger(book));
  if (!finance) log('Denial checks only. Confirm the same user can open an assigned page.');
  log('Passed ' + passed + ' | Failed ' + failed);
  return failed === 0;
}

async function main() {
  const role = process.argv[2]?.toUpperCase();
  if (!roles.includes(role) || process.argv.length !== 3 || !process.stdin.isTTY) {
    console.error('Use an interactive terminal. Example: node .\\ElectroMart-Check.mjs SHOP_ADMIN');
    return 2;
  }
  const silent = new Writable({ write(_data, _encoding, done) { done(); } });
  const reader = createInterface({ input: process.stdin, output: silent, terminal: true, historySize: 0 });
  reader.on('SIGINT', () => { reader.close(); process.exit(130); });
  process.stdout.write('Local DEV access token (hidden), then Enter: ');
  let token;
  try {
    token = (await reader.question('')).trim().replace(/^Bearer\s+/i, '');
  } finally {
    reader.close();
    process.stdout.write('\n');
  }
  if (!token || /\s/.test(token)) {
    console.error('Missing or invalid access token.');
    return 2;
  }
  return (await run(role, token)) ? 0 : 1;
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  try { process.exitCode = await main(); }
  catch { console.error('Check interrupted. Verify the Node version and local session.'); process.exitCode = 2; }
}