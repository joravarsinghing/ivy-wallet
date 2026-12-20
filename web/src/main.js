import { autoBackupDue, backupDay, backupDue, hasWalletData } from './backup-reminder.js';
import './style.css';
import googleMark from './google-mark.svg?raw';
import { closeDriveSession, connectDrive, downloadDriveBackup, driveAccount, driveAvailable, listDriveBackups, prepareDrive, uploadWebBackup } from './drive.js';
import { balances, blankWallet, decodeNativeReceipt, isPosted, limit, minor, money, nativeReceiptSummary, normalizeWallet, readWalletFile, supportedAccountCurrency } from './wallet.js';
import { loadWallet, saveWallet as storeWallet, WalletChangedError } from './storage.js';
import { browserInvite, equalLedger, finishUpload, heldProtectedTransactions, linkedDevices, linkBrowser, mergeLedger, missingLedgerReferences, prepareUpload, pullLedger, reassignLedgerReferences, registerBrowser, rejectedSyncAccounts, revokeBrowser, syncAvailable, walletWithLedger, webLedger } from './sync.js';
import { icon } from './icons.js';
import { defaultPins, destinations, pinnable, planning, shortLabels, validPins } from './destinations.js';
import { cashFlow, colorOf, dateInput, periodDates, periods, spending, trend, walletTotals, widgets } from './dashboard.js';
import { decimalMinor, importedData, importedRows, outstanding, settlementMinor, sourceDate } from './imported.js';
import { csvCell, evidenceBytes, evidenceLimit, evidenceName, namedEvidence, readEvidence, totalEvidenceLimit } from './claims.js';

const screen = document.querySelector('main');
const status = document.querySelector('#status');
const input = document.querySelector('#backup-file');
const editor = document.querySelector('#editor');
const safe = value => (typeof value === 'string' || typeof value === 'number' ? String(value) : '')
  .replace(/[&<>"']/g, char =>
  ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[char]);
const date = value => new Intl.DateTimeFormat(undefined, { dateStyle: 'medium' }).format(value);
const button = (action, label, glyph = '', style = 'secondary') =>
  `<button type="button" class="${style}" data-action="${action}">${glyph ? icon(glyph) : ''}${label}</button>`;

let syncState;
let syncRunning = false;
let syncMessage = '';
let syncConflict;
let syncReferences;
let syncStopped = false;

let driveWorking = '';
let driveError = '';
let driveReady = false;
let driveFiles = null;
let autoBackupFailed = false;
let pendingBackupStamp;
let storageStatus = '';
let walletStamp;
let exitGuardActive = false;
let wallet = blankWallet();
let walletRevision = 0;
let accountsById = new Map();
let categoriesById = new Map();
let recentFirst = [];
let activityFirst = [];
let searchEntries;

async function saveWallet(value, revision, sync) {
  const result = await storeWallet(value, revision, sync, value !== wallet && !equalLedger(value, wallet));
  walletStamp = result.stamp;
  refreshExitGuard();
  return result.revision;
}

function closeReminder(event) {
  event.preventDefault();
  event.returnValue = '';
}

function refreshExitGuard() {
  const needed = preferences.backupExitPrompt !== false && backupDue(wallet, walletStamp, preferences);
  if (needed === exitGuardActive) return;
  exitGuardActive = needed;
  if (needed) window.addEventListener('beforeunload', closeReminder);
  else window.removeEventListener('beforeunload', closeReminder);
}

function setWallet(value) {
  wallet = value;
  accountsById = new Map(value.accounts.map(item => [item.id, item]));
  categoriesById = new Map(value.categories.map(item => [item.id, item]));
  activityFirst = [...value.transactions].sort((a, b) => (b.dateTime ?? b.dueDate ?? 0) - (a.dateTime ?? a.dueDate ?? 0));
  recentFirst = value.transactions.filter(row => row.dateTime !== null).sort((a, b) => b.dateTime - a.dateTime);
  searchEntries = null;
  refreshExitGuard();
}
let available = true;
let busy = false;
let pendingImport = null;
let search = '';
let filter = 'all';
let shown = 60;
let messageTimeout;
let route = 'overview';
let detail = '';
let native = {};
let nativeSource;
let parentRoute = '';
let period = '30';
let customPeriod = [];
let showTrend = false;
let showAccounts = false;
let claimCompleted = false;
let claimSearch = '';
let claimPayer = '';
let claimCategory = '';
let activityAccount = '';
let activityStart = '';
let activityEnd = '';
let activityCategory = '';
let chartCurrency = '';
const nav = document.querySelector('.navigation');
const preferenceKey = 'jvy-wallet-preferences';
let preferences = {};
try {
  const saved = JSON.parse(localStorage.getItem(preferenceKey));
  if (saved && typeof saved === 'object' && !Array.isArray(saved)) preferences = saved;
} catch { /* defaults */ }
let pins = validPins(preferences.pins);

function updatePreferences(changes) {
  try {
    const latest = JSON.parse(localStorage.getItem(preferenceKey));
    if (latest && typeof latest === 'object' && !Array.isArray(latest)) preferences = { ...preferences, ...latest };
  } catch { /* browser storage can be disabled */ }
  preferences = { ...preferences, ...changes };
  document.documentElement.dataset.theme = ['light', 'dark', 'amoled'].includes(preferences.theme) ? preferences.theme : 'system';
  try { localStorage.setItem(preferenceKey, JSON.stringify(preferences)); } catch { /* current session */ }
  refreshExitGuard();
}
updatePreferences({});

const format = (total, currency) => {
  if (preferences.hideAmounts && total !== null && currency) return '••••';
  return total !== null && /^[A-Z]{3}$/.test(currency ?? '') ? safe(money(total, currency)) : '—';
};
const fab = (action, label) => button(action, label, 'plus', 'primary fab');
const iconButton = (action, label, glyph, extra = '') =>
  `<button type="button" class="icon-button" data-action="${action}" aria-label="${label}" title="${label}" ${extra}>${icon(glyph)}</button>`;
function going(key, id) {
  const route = '#' + key;
  if (typeof id !== 'string' || !id || id.length > 128) return route;
  try { return route + '/' + encodeURIComponent(id); } catch { return route; }
}
const numeral = (value, currency) => format(decimalMinor(value), currency);
const fileSize = bytes => {
  const units = ['B', 'KB', 'MB', 'GB'];
  let value = Number.isFinite(bytes) ? Math.max(0, bytes) : 0;
  let unit = 0;
  while (value >= 1024 && unit < units.length - 1) { value /= 1024; unit += 1; }
  return `${value >= 10 || unit === 0 ? Math.round(value) : value.toFixed(1)} ${units[unit]}`;
};


function report(message, error = false) {
  clearTimeout(messageTimeout);
  status.textContent = message;
  status.classList.toggle('error', error);
  status.classList.toggle('above-fab', Boolean(screen.querySelector('.fab')));
  if (message) messageTimeout = setTimeout(() => { status.textContent = ''; }, error ? 9000 : 4200);
}

const account = id => accountsById.get(id);
const category = id => categoriesById.get(id)?.name;

function activityRow(row) {
  const from = account(row.accountId);
  const to = account(row.toAccountId);
  const when = row.dateTime !== null ? date(row.dateTime) : row.dueDate !== null ? date(row.dueDate) : 'No date';
  const scheduled = !isPosted(row);
  const amount = from ? format(minor(row.amount), from.currency) : 'Currency unknown';
  const sign = row.type === 'EXPENSE' ? '−' : row.type === 'INCOME' ? '+' : '';
  const details = [from?.name ?? 'Missing account', row.type === 'TRANSFER' ? to?.name : category(row.categoryId), when].filter(Boolean);
  return `<button type="button" class="ledger-row" data-action="record" data-id="${safe(row.id)}">
    <span class="account-icon ${row.type.toLowerCase()}">${icon(row.type.toLowerCase())}</span><span class="ledger-copy"><strong>${safe(row.title)}</strong><span>${details.map(safe).join(' · ')}</span>
    ${row.needsReview ? '<small>Needs review</small>' : scheduled ? '<small>Scheduled</small>' : ''}</span>
    <span class="amount ${row.type.toLowerCase()}">${preferences.hideAmounts ? '' : sign}${amount}</span>
  </button>`;
}

function badge(item) {
  const tint = colorOf(item);
  return `<span class="account-icon"${tint ? ` style="--badge:${tint}"` : ''}>${icon('account')}</span>`;
}

function accountRows(items, totals) {
  return `<ul class="accounts">${items.map(item => `<li><a class="account-row" href="${safe(going('accounts', item.id))}">
    ${badge(item)}<span><strong>${safe(item.name)}</strong>${item.includeInBalance ? '' : '<small>Excluded from wallet balance</small>'}</span>
    <strong class="amount">${format(totals.get(item.id), item.currency)}</strong>
  </a></li>`).join('')}</ul>`;
}

function balanceAmounts(totals) {
  return totals.size ? `<ul class="balance-amounts">${[...totals].map(([currency, total]) =>
    `<li class="amount">${format(total, currency)}</li>`).join('')}</ul>` : '<p class="quiet">No accounts included in wallet balance.</p>';
}

function flowSummary(totals) {
  const values = [['Income', 'income'], ['Expenses', 'expense']];
  return `<div class="flow-summary">${values.map(([label, key]) => `<section class="panel inset">
    <h2><span class="swatch ${key}"></span>${label}</h2>
    ${[...totals].map(([currency, item]) => `<p class="amount ${key}">${format(item[key], currency)}</p>`).join('')}
    </section>`).join('')}</div>`;
}

function overview() {
  if (!wallet.accounts.length) return `${heading(wallet.name ? 'Hi ' + wallet.name : 'Home', iconButton('activity', 'Search transactions', 'search'))}
    <section class="welcome"><h2>Open your wallet</h2>
      <p>Create your first account or open a saved wallet.</p>
      <div class="actions">${button('account', 'New account', 'plus', 'primary')}${syncState ? '' : button('import', 'Import data', 'import')}</div>
    </section>`;
  const byAccount = balances(wallet);
  const totals = walletTotals(wallet, byAccount);
  const dates = periodDates(period, customPeriod);
  const flow = cashFlow(wallet, ...dates);
  const currencies = [...new Set([...(wallet.currency ? [wallet.currency] : []), ...flow.keys()])];
  const activeCurrency = currencies.includes(chartCurrency) ? chartCurrency : currencies[0] ?? wallet.accounts[0].currency;
  const activeFlow = flow.get(activeCurrency);
  const review = wallet.transactions.some(row => row.needsReview && isPosted(row));
  const recent = [];
  for (const row of recentFirst) {
    if (row.dateTime < dates[0]) break;
    if (isPosted(row) && row.dateTime <= dates[1]) recent.push(row);
    if (recent.length === 5) break;
  }
  const periodLabel = Number.isFinite(dates[0]) ? safe(date(dates[0]) + ' – ' + date(dates[1])) : 'All time';
  const hidden = Array.isArray(preferences.hiddenWidgets) ? preferences.hiddenWidgets : [];
  const order = Array.isArray(preferences.widgets) && preferences.widgets.length === widgets.length &&
    widgets.every(item => preferences.widgets.includes(item)) ? preferences.widgets : widgets;
  const cards = {
    'Account summary': accountRows(showAccounts ? wallet.accounts : wallet.accounts.slice(0, 3), byAccount) +
      (wallet.accounts.length > 3 ? button('toggle-accounts', showAccounts ? 'Show fewer accounts' : 'Show all accounts', '', 'text') : ''),
    'Balance trend': activeFlow ? trend(activeFlow, activeCurrency, dates, format, showTrend) : '<p class="quiet">No activity in this period.</p>',
    'Where your money went': activeFlow ? spending(activeFlow, activeCurrency, wallet.categories, safe, format) : '<p class="quiet">No spending in this period.</p>',
    'Recent activity': recent.length ? recent.map(activityRow).join('') : '<p class="quiet">No recent transactions in this period.</p>',
  };
  return `${heading(wallet.name ? 'Hi ' + wallet.name : 'Home', iconButton('activity', 'Search transactions', 'search'))}
    <section class="home-balance"><p class="quiet">Current balance · Today</p>${balanceAmounts(totals)}
      ${review ? '<p class="quiet">Records that need review are excluded from totals.</p>' : ''}</section>
    <div class="date-controls">
      <div class="date-presets" aria-label="Date presets">${periods.map(([key, label]) =>
        `<button type="button" class="secondary" data-action="period" data-id="${key}" aria-pressed="${period === key}">${label}</button>`).join('')}</div>
      ${iconButton('period-dialog', 'Choose a date range', 'plan')}
    </div>
    <p class="quiet">Showing · ${periodLabel}</p>
    ${flowSummary(flow.size ? flow : new Map([[activeCurrency,{ income: 0n, expense: 0n }]]))}
    <div class="dashboard-tools"><span>Your dashboard</span>${button('customize', 'Customize', '', 'text')}</div>
    ${currencies.length > 1 ? `<label class="currency-choice">Chart currency <select id="chart-currency">${currencies.map(code =>
      `<option${code === activeCurrency ? ' selected' : ''}>${safe(code)}</option>`).join('')}</select></label>` : ''}
    <div class="dashboard">${order.filter(title => !hidden.includes(title)).map(title => `<section class="panel inset dashboard-card">
      <div class="card-heading"><div><h2>${title === 'Balance trend' ? 'Cash-flow trend' : title}</h2>${title === 'Account summary' ? '' : `<p class="quiet">Period · ${periodLabel}</p>`}</div>
      ${title === 'Recent activity' ? `<a class="text button-link" href="#activity">View history</a>` : ''}</div>${cards[title]}</section>`).join('')}</div>
    ${fab('add', 'Transaction')}`;
}

function activity() {
  const count = [filter !== 'all', activityAccount, activityStart || activityEnd, activityCategory].filter(Boolean).length;
  return `${heading('Transactions')}
    <div class="list-tools"><label class="search-field">${icon('search')}<input type="search" id="search" aria-label="Search transactions" placeholder="Search transactions…" value="${safe(search)}"></label>
      ${iconButton('activity-filter', count ? `Filters, ${count} active` : 'Filters', 'filter', count ? 'data-active="true"' : '')}</div>
    <div id="results"></div>${fab('add', 'Transaction')}`;
}

function listActivity() {
  const results = document.querySelector('#results');
  if (!results) return;
  const term = search.toLocaleLowerCase().trim();
  const from = activityStart ? Date.parse(activityStart + 'T00:00:00') : -Infinity;
  const to = activityEnd ? Date.parse(activityEnd + 'T23:59:59.999') : Infinity;
  if (term && !searchEntries) {
    searchEntries = new Map(activityFirst.map(row => [row.id, [row.title, row.description,
      account(row.accountId)?.name, account(row.toAccountId)?.name, category(row.categoryId)].filter(Boolean)
      .map(value => value.toLocaleLowerCase())]));
  }
  const rows = [];
  const now = Date.now();
  for (const row of activityFirst) {
    if (filter !== 'all' && filter !== row.type && !(filter === 'scheduled' && !isPosted(row, now))) continue;
    if (activityAccount && row.accountId !== activityAccount && row.toAccountId !== activityAccount) continue;
    if (activityCategory && row.categoryId !== activityCategory) continue;
    const when = row.dateTime ?? row.dueDate;
    if ((activityStart || activityEnd) && (when === null || when < from || when > to)) continue;
    if (term && !searchEntries.get(row.id).some(value => value.includes(term)) &&
      !(preferences.hideAmounts !== true && row.amount.includes(term))) continue;
    rows.push(row);
    if (rows.length > shown) break;
  }
  results.innerHTML = rows.length ? `<div class="ledger">${rows.slice(0, shown).map(activityRow).join('')}</div>
    ${rows.length > shown ? `<div class="more">${button('more', 'More transactions')}</div>` : ''}`
    : '<p class="empty">No matching transactions.</p>';
}

function heading(title, actions = '') {
  const parent = detail ? route : parentRoute || (route === 'drive' ? 'settings' : planning.includes(route) ? 'plan' : 'more');
  const back = detail || !pins.includes(route);
  return `<header class="page-heading"><div>${back ? `<a class="icon-button" href="${safe(going(parent))}" data-action="back" aria-label="Back">${icon('back')}</a>` : ''}
    <h1>${safe(title)}</h1></div>${actions}</header>`;
}

function hubLink(key) {
  const [title, glyph, description] = destinations[key];
  const caption = ['budgets', 'goals', 'planned', 'loans', 'worth', 'splits'].includes(key) ?
    'View records from an Android backup' : description;
  return `<a class="hub-card"  href="${going(key)}">${icon(glyph)}<span><strong>${safe(title)}</strong>${caption ? `<span>${safe(caption)}</span>` : ''}</span>${icon('next')}</a>`;
}

function hub(isPlan) {
  let items = isPlan ? planning : ['activity', 'reports', 'categories', ...pinnable.filter(key => !pins.includes(key)), 'settings'];
  items = [...new Set(items)].filter(key => key !== 'more' && key !== 'overview');
  return `${heading(isPlan ? 'Plan' : 'More', isPlan ? '' : iconButton('settings', 'Settings', 'settings'))}
    <div class="hub-list">${items.map(hubLink).join('')}</div>
    ${isPlan ? `<p class="quiet">Financial Health, the Financial Guide and Scenario Lab are available in the Android app.
      ${wallet.androidSource ? 'Planning records shown here are read-only snapshots from your Android backup.' : ''}</p>`
      : button('navigation', 'Edit navigation', 'settings', 'secondary')}`;
}

function accountsView() {
  const byAccount = balances(wallet);
  const item = detail ? account(detail) : null;
  if (detail) {
    if (!item) return `${heading('Account')}<p class="quiet">This account is unavailable.</p>`;
    const activity = [];
    for (const row of activityFirst) {
      if (row.accountId === item.id || row.toAccountId === item.id) activity.push(row);
      if (activity.length > 20) break;
    }
    return `${heading(item.name, iconButton('edit-account', 'Edit account', 'settings'))}
      <section class="panel inset account-balance"><p class="quiet">${safe(item.currency)} · ${item.includeInBalance ? 'Included in wallet' : 'Excluded from wallet'}</p>
        <p class="amount">${format(byAccount.get(item.id), item.currency)}</p>
        ${!activity.length ? button('opening-balance', 'Enter opening balance', '', 'text') : ''}</section>
      <h2>Transactions</h2>${activity.slice(0, 20).map(activityRow).join('') || '<p class="quiet">No transactions yet.</p>'}
      ${activity.length > 20 ? button('account-history', 'View all transactions', 'next', 'text') : ''}
      ${fab('add', 'Transaction')}`;
  }
  return `${heading('Accounts')}<p class="quiet page-intro">Your everyday money, in one place</p>
    <section class="panel inset account-balance"><h2>Wallet balance</h2>${balanceAmounts(walletTotals(wallet, byAccount))}</section>
    <div class="account-directory">${wallet.accounts.map(entry => `<section class="panel">${accountRows([entry], byAccount)}</section>`).join('') ||
      '<p class="quiet">Create an account or import your wallet to see your balances.</p>'}</div>${fab('account', 'Account')}`;
}

function snapshotNote() {
  const openedAt = preferences.androidBackupOpenedAt;
  return wallet.androidSource ?
    `<p class="quiet page-intro">From your Android backup${Number.isFinite(openedAt) ? ' opened ' + safe(date(openedAt)) : ''}. Open a newer backup in an unlinked browser profile to refresh these records.</p>` :
    '<p class="quiet page-intro">These records are managed in the Android app. Open an Android backup to view them here.</p>';
}

function snapshotCard(title, meta, value = '', href = '') {
  const content = `<div><h2>${safe(title)}</h2><p class="quiet">${safe(meta)}</p></div>${value ? `<strong class="amount">${value}</strong>` : ''}`;
  return href ? `<a class="panel snapshot-card" href="${safe(href)}">${content}${icon('next')}</a>` : `<section class="panel snapshot-card">${content}</section>`;
}

function sourceRows(key, source = native) { return importedRows(source, key); }
function showSourceDate(value) {
  const parsed = sourceDate(value);
  return parsed === null ? '' : date(parsed);
}

function snapshots(key) {
  const title = destinations[key][0];
  const cards = {
    budgets: () => sourceRows('budgets').map(row => snapshotCard(row.name || 'Budget', 'Budget limit', numeral(row.amount, wallet.currency))),
    upcoming: () => sourceRows('plannedPaymentRules').map(row => snapshotCard(row.title || 'Planned payment',
      [row.oneTime ? 'One-time rule' : 'Recurring rule', showSourceDate(row.startDate), account(row.accountId)?.name].filter(Boolean).join(' · '),
      numeral(row.amount, account(row.accountId)?.currency))),
    goals: () => sourceRows('goals').map(row => snapshotCard(row.name || 'Savings goal', [row.isActive === false ? 'Inactive' : 'Target',
      showSourceDate(row.deadline)].filter(Boolean).join(' · '), numeral(row.targetAmount, wallet.currency))),
    loans: () => sourceRows('loans').map(row => snapshotCard(row.name || 'Loan', 'Original loan amount', numeral(row.amount, wallet.currency))),
    worth: () => sourceRows('items', native.wealth).map(row => snapshotCard(row.name || 'Net worth item',
      [String(row.kind || '').replaceAll('_', ' ').toLowerCase(), row.currency].filter(Boolean).join(' · '))),
  };
  const rows = cards[key]();
  return `${heading(title)}${snapshotNote()}<div class="snapshot-list">${rows.join('') || '<p class="quiet">No records to show. Open an Android backup in an unlinked browser profile to view these records.</p>'}</div>`;
}

function claimCards(key) {
  const split = key === 'splits';
  const title = destinations[key][0];
  const source = sourceRows('settlements').filter(row => row.kind === (split ? 'SHARED_BILL' : 'REIMBURSEMENT'));
  const records = source.map(row => {
    const balances = Array.isArray(row.balances) ? row.balances : [];
    const contributors = split && Array.isArray(row.splitContributions)
      ? row.splitContributions.filter(person => person?.amount > 0)
      : [];
    const party = contributors.length > 1 ? `${contributors.length} people paid`
      : split ? contributors[0]?.person ?? row.payer ?? row.selfName ?? 'You' : balances[0]?.from;
    const completed = (balances.length > 0 || contributors.length > 0) &&
      balances.every(balance => outstanding(balance) === 0);
    return { ...row, balances, title: row.title || title, amount: settlementMinor(row.total, row.currency),
      party: typeof party === 'string' ? party : '', completed,
      date: row.expenseDate ?? row.createdAt, status: completed ? 'Completed' : split ? 'Open' : row.submitted ? 'Submitted' : 'To submit' };
  });
  if (!split) records.push(...wallet.claims.map(row => ({
    ...row, web: true, party: row.payer, date: row.expenseDate, amount: minor(row.amount),
    completed: row.status === 'received',
    status: { draft: 'To submit', submitted: 'Submitted', received: 'Received' }[row.status],
  })));
  return records;
}

function claimDetail(record, title) {
  if (!record) return `${heading(title)}<p class="quiet">This record is unavailable.</p>`;
  const lines = record.balances ?? [];
  const receipts = record.web ? [] : wallet.nativeReceipts.filter(file => file.claimId === record.id);
  return `${heading(record.title, record.web ? iconButton('edit-claim', 'Edit claim', 'settings') : '')}
    ${record.web ? '' : snapshotNote()}
    <section class="panel inset account-balance"><p class="quiet">${route === 'splits' ? 'Bill total' : 'Claim total'} · ${safe(record.status)}</p>
      <p class="amount">${format(record.amount, record.currency)}</p>
      <p class="quiet">${[record.party, category(record.categoryId), showSourceDate(record.date)].filter(Boolean).map(safe).join(' · ')}</p></section>
    ${record.web ? `<div class="snapshot-list"><h2>Evidence</h2>
      ${(record.evidence ?? []).map(file => `<div class="panel snapshot-card evidence-row"><span>${safe(file.name)}</span>
        ${iconButton('download-evidence', 'Download ' + safe(file.name), 'export', `data-id="${safe(file.id)}"`)}
        ${iconButton('rename-evidence', 'Rename ' + safe(file.name), 'settings', `data-id="${safe(file.id)}"`)}
      </div>`).join('') || '<p class="quiet">No evidence attached.</p>'}
      </div><p class="quiet">Claim status changes do not post a transaction. Record money received in Transactions to update your balance.</p>` :
        `<h2>Payments</h2><div class="snapshot-list">${lines.filter(Boolean).map(balance => snapshotCard(
          `${balance.from ?? record.selfName ?? 'You'} pays ${balance.to ?? record.selfName ?? 'you'}`,
          'Remaining', format(settlementMinor(outstanding(balance), record.currency), record.currency))).join('')}</div>
        ${receipts.length ? `<h2>Receipt attachments</h2><div class="snapshot-list">${receipts.map(file => `<div class="panel snapshot-card evidence-row"><span>${safe(file.name)}</span>
          ${iconButton('download-evidence', 'Download ' + safe(file.name), 'export', `data-id="${safe(file.receiptId)}"`)}
        </div>`).join('')}</div><p class="quiet">Android receipt attachments are read-only here. Edit the claim in Android to change them.</p>` : ''}`}
    ${record.notes ? `<p class="record-note">${safe(record.notes)}</p>` : ''}`;
}

function filteredClaims(key) {
  const term = claimSearch.trim().toLocaleLowerCase();
  return claimCards(key).filter(row => row.completed === claimCompleted &&
    (!claimPayer || claimPayer === row.party) &&
    (!claimCategory || claimCategory === row.categoryId) &&
    (!term || [row.title, row.party, row.notes, category(row.categoryId)].some(value => typeof value === 'string' && value.toLocaleLowerCase().includes(term))))
    .sort((a, b) => (sourceDate(b.date) ?? 0) - (sourceDate(a.date) ?? 0));
}

function renderClaimResults() {
  const results = document.querySelector('#claim-results');
  if (!results) return;
  results.innerHTML = filteredClaims(route).map(row => {
    const meta = [row.status, row.party, category(row.categoryId), showSourceDate(row.date)].filter(Boolean).join(' · ');
    return snapshotCard(row.title, meta, format(row.amount, row.currency),
      typeof row.id === 'string' ? going(route, row.id) : '');
  }).join('') || '<p class="quiet">No matching records.</p>';
}

function claims(key) {
  const split = key === 'splits';
  const title = destinations[key][0];
  if (detail) return claimDetail(claimCards(key).find(row => row.id === detail), title);
  const active = [claimPayer, claimCategory].filter(Boolean).length;
  return `${heading(title)}${split ? snapshotNote() : ''}
    <div class="list-tools"><label class="search-field">${icon('search')}<input type="search" id="claim-search" aria-label="Search ${split ? 'bill splits' : 'claims'}" placeholder="Search ${split ? 'bill splits' : 'claims'}…" value="${safe(claimSearch)}"></label></div>
    <div class="actions claim-controls"><button class="secondary" data-action="claim-open" aria-pressed="${!claimCompleted}">In progress</button>
    <button class="secondary" data-action="claim-completed" aria-pressed="${claimCompleted}">Completed</button>
    ${split ? '' : `${iconButton('claim-filter', active ? `Filters, ${active} active` : 'Filters', 'filter', active ? 'data-active="true"' : '')}
      ${iconButton('claim-export', 'Export reimbursements', 'export')}`}</div>
    <div class="snapshot-list" id="claim-results"></div>${split ? '' : fab('new-claim', 'Claim')}`;
}

function openClaim(item) {
  const payers = [...new Set(claimCards('claims').map(row => row.party).filter(Boolean))];
  const defaultCurrency = item?.currency ?? wallet.currency ?? '';
  dialog(item ? 'Edit claim' : 'New claim', `<form data-form="claim" data-id="${safe(item?.id)}">
    <label>Claim name <input name="title" required maxlength="120" value="${safe(item?.title)}"></label>
    <label>Who will pay? <input name="payer" required maxlength="120" list="known-payers" value="${safe(item?.payer)}"></label>
    <datalist id="known-payers">${payers.map(name => `<option value="${safe(name)}"></option>`).join('')}</datalist>
    <div class="compact-grid"><label>Amount <input name="amount" required inputmode="decimal" maxlength="18" value="${safe(item?.amount)}"></label>
    <label>Currency <input name="currency" required maxlength="3" pattern="[A-Za-z]{3}" value="${safe(defaultCurrency)}"></label></div>
    <label>Expense date <input name="date" type="date" required value="${safe(item?.expenseDate ?? dateInput(new Date()))}"></label>
    <label>Category <select name="category"><option value="">Uncategorized</option>${categoryOptions(item?.categoryId)}</select></label>
    <p class="quiet">Changing status leaves your balance unchanged. Record the actual deposit in Transactions when it arrives.</p>
    <label>Status <select name="status">${[['draft','To submit'], ['submitted','Submitted'], ['received','Received']].map(([key, label]) => option(key, label, item?.status)).join('')}</select></label>
    <label>Evidence <input type="file" name="files" accept="image/jpeg,image/png,image/webp,image/heic,image/heif,application/pdf,.heic,.heif,.pdf" multiple></label>
    ${(item?.evidence ?? []).map(file => `<label class="check"><input name="remove" type="checkbox" value="${safe(file.id)}">Remove ${safe(file.name)}</label>`).join('')}
    <label>Notes (optional) <textarea name="notes" maxlength="2000">${safe(item?.notes)}</textarea></label>
    <button class="primary" type="submit">Save claim</button>
  </form>`);
}

function openClaimFilters() {
  const payers = [...new Set(claimCards('claims').map(row => row.party).filter(Boolean))].sort((a, b) => a.localeCompare(b));
  dialog('Reimbursement filters', `<form data-form="claim-filters">
    <label>Payer <select name="payer"><option value="">All payers</option>${payers.map(name => option(name, name, claimPayer)).join('')}</select></label>
    <label>Category <select name="category"><option value="">All categories</option>${categoryOptions(claimCategory)}</select></label>
    <div class="actions">${button('clear-claim-filters', 'Clear filters', '', 'text')}<button class="primary" type="submit">Apply filter</button></div>
  </form>`);
}

function claimExport() {
  const rows = [['Claim', 'Payer', 'Category', 'Expense date', 'Currency', 'Amount', 'Status', 'Evidence files']];
  for (const item of filteredClaims('claims')) {
    const timestamp = sourceDate(item.date);
    const amount = item.amount === null ? '' : `${item.amount / 100000000n}.${String(item.amount % 100000000n).padStart(8, '0').replace(/0+$/, '') || '00'}`;
    const attachments = [...(item.evidence ?? []).map(file => file.name),
      ...wallet.nativeReceipts.filter(file => file.claimId === item.id).map(file => file.name)];
    rows.push([item.title, item.party, category(item.categoryId), timestamp === null ? '' : dateInput(new Date(timestamp)),
      item.currency, amount, item.status, attachments.join(' | ')]);
  }
  download('\ufeff' + rows.map(row => row.map(csvCell).join(',')).join('\r\n'), 'Jvy_Wallet_Reimbursements.csv', 'text/csv;charset=utf-8');
}

function settings() {
  return `${heading('Settings')}<div class="settings-stack">${syncCard()}${backups()}
    <section class="panel inset dashboard-card"><h2>Appearance</h2>
      <label>Theme <select id="theme">${['system', 'light', 'dark', 'amoled'].map(theme => `<option value="${theme}"${preferences.theme === theme ? ' selected' : ''}>${theme === 'amoled' ? 'AMOLED' : theme[0].toUpperCase() + theme.slice(1)}</option>`).join('')}</select></label>
      <label class="check"><input id="hide-balances" type="checkbox"${preferences.hideAmounts ? ' checked' : ''}> Hide amounts</label>
      ${button('navigation', 'Edit navigation', 'settings', 'secondary')}
    </section>
    <section class="panel inset dashboard-card"><h2>Help</h2>${button('wallet-help', 'Wallet quick guide', '', 'text')}</section>
    </div>`;
}

function syncCard() {
  if (!syncAvailable) return '';
  return `<section class="panel inset dashboard-card"><h2>Linked devices</h2>
    <p class="quiet" role="status">${safe(syncMessage || (syncState ? 'This browser is linked.' : 'Use this wallet on its own or sync it with another device.'))}</p>
    <div class="actions">${syncState ?
      (syncStopped ? button('sync-unlink', 'Clear browser link') : button('sync-now', 'Sync now')) +
        ((syncConflict || syncReferences) ? button('sync-resolve', 'Review conflicts', '', 'primary') : '') +
        (syncState.owner && !syncStopped ? button('sync-manage', 'Manage devices') : '') +
        (syncState.held?.length ? button('sync-download-held', 'Download held edits', 'export') : '') :
      button('sync-setup', 'Set up sync') + button('sync-link', 'Link to a wallet')}</div></section>`;
}

async function manageBrowserLinks(action, id) {
  busy = true;
  try {
    if (action === 'sync-invite') {
      if (!syncState.revision) throw new Error('Wait for the first wallet sync before linking a device.');
      const code = await browserInvite(syncState);
      dialog('Link another device', `<div class="record-body">
        <p>Paste this code under Linked devices on the other browser. It expires in five minutes and can be used once.</p>
        <label>Link code <textarea readonly rows="3">${safe(code)}</textarea></label>
      </div>`);
      return;
    }
    if (action === 'sync-revoke') await revokeBrowser(syncState, id);
    const devices = await linkedDevices(syncState);
    dialog('Manage devices', `<div class="record-body">
      <p class="quiet">Revoking a device stops future sync. It keeps records already saved on that device.</p>
      <dl>${devices.map(device => `<dt>${safe(device.name)}</dt><dd>${device.owner ? 'Owner' :
        `<button type="button" class="secondary" data-action="sync-revoke" data-id="${safe(device.id)}">Revoke access</button>`}</dd>`).join('')}</dl>
      ${button('sync-invite', 'Create link code', '', 'primary')}
    </div>`);
  } catch (error) {
    const warning = document.createElement('p');
    warning.setAttribute('role', 'alert');
    warning.className = 'dialog-error';
    warning.textContent = error.message || 'Couldn’t manage linked devices.';
    if (editor.open) editor.append(warning);
    else report(warning.textContent, true);
  } finally { busy = false; }
}

function conflictValue(row) {
  if (!row) return 'Deleted';
  const label = row.title ?? row.name ?? row.id;
  const details = [preferences.hideAmounts ? null : row.amount, row.currency, row.dateTime == null ? null : date(row.dateTime)].filter(value => value != null);
  return safe([label, ...details].join(' · '));
}

function openSyncConflicts() {
  if (syncReferences) {
    const { problems, ledger, local } = syncReferences;
    const accounts = new Map(local.accounts.map(account => [account.id, account]));
    dialog('Review missing accounts or categories', `<form data-form="sync-resolve">
      <p>Changes are saved in this browser. Choose where these transactions belong before sharing them.</p>
      ${problems.flatMap(({ row, fields }) => fields.map(field => {
        const currency = accounts.get(row[field])?.currency ?? local.currency;
        const choices = field === 'categoryId' ? '<option value="uncategorized">Uncategorized</option>' :
          ledger.accounts.filter(account => (account.currency ?? ledger.currency) === currency).map(account =>
            option(account.id, account.name, '')).join('');
        const label = field === 'toAccountId' ? 'Destination account' : field === 'accountId' ? 'Account' : 'Category';
        return `<label>${safe(row.title ?? 'Transaction')} · ${label}
          <select name="reference/${safe(row.id)}/${field}" required><option value="">Choose a replacement</option>${choices}</select></label>`;
      })).join('')}
      <p>If there’s no suitable account, create one in this browser and review the transaction again.</p>
      <button type="submit" class="primary">Apply choices</button></form>`);
    return;
  }
  if (!syncConflict) return;
  dialog('Review sync conflicts', `<form data-form="sync-resolve">
    <p>Choose which version to keep for each record.</p>
    ${syncConflict.conflicts.map(item => `<label>${safe(item.field)}
      <select name="${safe(item.field + '/' + item.id)}" required>
        <option value="">Choose a version</option>
        <option value="local"${item.remote || syncState?.webOwned ? '' : ' disabled'}>This browser · ${conflictValue(item.local)}</option>
        <option value="remote">Other device · ${conflictValue(item.remote)}</option>
      </select>
    </label>`).join('')}
    <button class="primary" type="submit">Apply choices</button></form>`);
}

async function completeBrowserUpload() {
  const current = syncState;
  if (!current.pending) return true;
  const next = await finishUpload(current);
  if (busy || syncState !== current) throw new WalletChangedError();
  walletRevision = await saveWallet(wallet, walletRevision, next);
  syncState = next;
  return next.revision === current.pending.request.revision + 1;
}

async function syncBrowser(choices = {}) {
  if (!syncState || syncRunning || syncStopped || busy || document.hidden) return;
  if (editor.open && !Object.keys(choices).length) return;
  syncRunning = true;
  const reviewed = syncConflict ?? syncReferences;
  const priorMessage = syncMessage;
  let viewChanged = false;
  try {
    await completeBrowserUpload();
    const started = walletRevision;
    const current = syncState;
    const remote = await pullLedger(current);
    if (busy || walletRevision !== started || syncState !== current) return;
    if (!current.base) {
      const updated = walletWithLedger(wallet, remote.ledger, current.webOwned);
      const next = { ...current, base: remote.ledger, revision: remote.revision };
      walletRevision = await saveWallet(updated, started, next);
      setWallet(updated);
      syncState = next;
      syncMessage = 'Wallet is up to date.';
      viewChanged = true;
      return;
    }
    if (!current.webOwned && !remote.ledger?.supportedCurrencies) {
      syncMessage = 'This Android device needs the current sync version before browser changes can upload.';
      return;
    }
    const local = webLedger(wallet, current.base, current.webOwned);
    const held = heldProtectedTransactions(local, remote.ledger,
      new Set(wallet.transactions.filter(row => row.local).map(row => row.id)));
    const sameReview = reviewed?.revision === remote.revision && equalLedger(reviewed.local, local);
    const applicable = sameReview && reviewed.problems ? reviewed.rowChoices :
      sameReview && reviewed.conflicts ? Object.fromEntries(reviewed.conflicts.flatMap(item => {
        const id = item.field + '/' + item.id;
        const choice = choices[id];
        return choice === 'remote' || choice === 'local' && (item.remote || current.webOwned) ? [[id, choice]] : [];
      })) : {};
    const merge = remote.ledger ? mergeLedger(current.base, local, remote.ledger, applicable) : { ledger: local, conflicts: [] };
    if (merge.conflicts.length) {
      syncReferences = undefined;
      syncConflict = { conflicts: merge.conflicts, revision: remote.revision, local };
      syncMessage = 'Some records changed on both devices. Review them to resume sync.';
      if (Object.keys(choices).length) openSyncConflicts();
      return;
    }
    syncConflict = undefined;
    let ledger = merge.ledger;
    const references = missingLedgerReferences(ledger, remote.ledger ?? current.base);
    if (references.length) {
      const repaired = sameReview && reviewed.problems ?
        reassignLedgerReferences(ledger, local, remote.ledger, references, choices) : null;
      if (!repaired) {
        syncReferences = { problems: references, ledger, revision: remote.revision, local, rowChoices: applicable };
        syncMessage = 'Some transactions need a replacement account or category before they can sync.';
        if (Object.keys(choices).length) openSyncConflicts();
        return;
      }
      ledger = repaired;
    }
    syncReferences = undefined;
    const rejectedAccounts = rejectedSyncAccounts(ledger, remote.ledger);
    if (rejectedAccounts.length) {
      syncMessage = 'Choose a supported currency for ' + rejectedAccounts.map(row => row.name).join(', ') + ' in Accounts to resume sync.';
      return;
    }
    const pending = equalLedger(ledger, remote.ledger) ? null : await prepareUpload(current, remote.revision, ledger);
    if (busy || walletRevision !== started || syncState !== current) return;
    if (remote.revision !== current.revision || pending || held.length) {
      const updated = walletWithLedger(wallet, ledger, current.webOwned);
      const next = { ...current, base: remote.ledger ?? current.base, revision: remote.revision, pending,
        held: [...new Map([...(current.held ?? []), ...held].map(row => [row.id, row])).values()] };
      walletRevision = await saveWallet(updated, started, next);
      viewChanged = !equalLedger(wallet, updated);
      setWallet(updated);
      syncState = next;
    }
    syncMessage = await completeBrowserUpload() ?
      (syncState.held?.length ? 'Edits to transactions linked to Android claims or splits are available to download.' : 'Wallet is up to date.') :
      'Another device changed the wallet. Sync will retry.';
    if (Object.keys(choices).length) editor.close();
  } catch (error) {
    syncStopped = error.status === 401;
    syncMessage = error instanceof WalletChangedError ? 'Reload this tab to see changes saved in another tab.' :
      error.status ? error.message : 'Sync is unavailable. Your local wallet is still available.';
  } finally {
    syncRunning = false;
    if (!editor.open && !busy && (viewChanged || route === 'settings' && priorMessage !== syncMessage)) render();
  }
}

function backupReminder() {
  if (!backupDue(wallet, walletStamp, preferences)) return '';
  return `<section class="panel inset dashboard-card backup-reminder" aria-label="Backup reminder">
    <h2>Back up your wallet</h2>
    <p class="quiet">Your wallet has changes newer than its last backup. Clearing Jvy’s site data can erase this browser’s copy.</p>
    <div class="actions">${button('export', 'Download backup', 'export', 'primary')}
      ${driveAvailable ? '<a class="secondary button-link" href="#drive">Google Drive backup</a>' : ''}
      ${button('backup-snooze', 'Remind me tomorrow', '', 'text')}</div>
  </section>`;
}

function downloadWalletFile() {
  const payload = new Blob([JSON.stringify(wallet)], { type: 'application/json' });
  if (payload.size > limit) {
    report('This wallet exceeds the 64 MB restore limit.', true);
    return false;
  }
  download(payload, `JvyWebBackup_${new Date().toISOString().replace(/[:.]/g, '-')}.json`);
  return true;
}

function startWalletDownload() {
  const stamp = walletStamp;
  if (!downloadWalletFile() || !stamp || !hasWalletData(wallet)) return;
  dialog('Save your backup', `<div class="record-body">
    <p>Check that the JSON file finished downloading. On iPhone, find it in Files or save it using the share menu.</p>
    ${button('backup-download-confirm', 'I saved the file', '', 'primary')}
  </div>`);
  pendingBackupStamp = stamp;
}

async function uploadCurrentBackup() {
  const email = driveAccount();
  const stamp = walletStamp;
  const payload = JSON.stringify(wallet);
  const filename = `Jvy_Web_Backup_${new Date().toISOString().replace(/[:.]/g, '-')}.json`;
  const saved = await uploadWebBackup(payload, filename, limit);
  updatePreferences({ driveBackup: { id: saved.id, at: Date.now(), email, stamp } });
  driveFiles = null;
}

async function maybeAutoBackup() {
  if (document.hidden || !navigator.onLine || busy || editor.open || driveWorking || autoBackupFailed ||
      !autoBackupDue(wallet, walletStamp, preferences, driveAccount())) return;
  const upload = async () => {
    // A different tab may have saved a newer wallet or completed the upload.
    const saved = await loadWallet();
    const latest = JSON.parse(localStorage.getItem(preferenceKey));
    if (latest) preferences = { ...preferences, driveBackup: latest.driveBackup, autoDriveEmail: latest.autoDriveEmail };
    if (saved.stamp !== walletStamp || document.hidden || busy || editor.open || driveWorking || autoBackupFailed ||
        !autoBackupDue(wallet, walletStamp, preferences, driveAccount())) return;
    await runDrive('Backing up to Drive…', async () => {
      try { await uploadCurrentBackup(); }
      catch (error) { autoBackupFailed = true; throw error; }
    }, 'export');
    if (autoBackupFailed && route !== 'drive') report('Drive backup paused. Download a backup or check Drive in Settings.', true);
  };
  try {
    if (navigator.locks) await navigator.locks.request('jvy-drive-auto-backup', { ifAvailable: true }, lock => lock && upload());
    else await upload();
  } catch {
    autoBackupFailed = true;
    report('Automatic backup paused. You can still download a backup.', true);
  }
}

function backups() {
  return `<section class="panel inset dashboard-card">
      <h2>Wallet backups</h2>
      <div class="actions"><a class="secondary button-link" href="#drive">${googleMark} Google Drive backup</a></div>
      <p class="quiet">Backups keep a copy outside this browser, including imported Android receipt attachments. Clearing Jvy’s site data can erase your local wallet.</p>
      <label class="check"><input id="backup-exit-prompt" type="checkbox"${preferences.backupExitPrompt !== false ? ' checked' : ''}>
        Warn before closing with a newer wallet</label>
      ${navigator.storage?.persist ? button('backup-protect', 'Protect local storage', '', 'text') : ''}
      ${storageStatus ? `<p role="status" class="quiet">${safe(storageStatus)}</p>` : ''}
      ${backupDue(wallet, walletStamp, preferences) ? '<p class="quiet">Your wallet has changes newer than its last backup.</p>' : ''}
      <div class="actions">${syncState ? '' : button('import', 'Import data', 'import', 'primary')}${button('export', 'Backup data', 'export')}</div>
      ${wallet.androidSource ? button('original', 'Download original Android JSON', 'export', 'text') : ''}
    </section>`;
}

function driveSettings() {
  const email = driveAccount();
  const backup = preferences.driveBackup;
  const saved = email && backup?.email === email && typeof backup.id === 'string' &&
    /^[A-Za-z0-9_-]{1,256}$/.test(backup.id) && Number.isFinite(backup.at) &&
    Number.isFinite(new Date(backup.at).getTime()) ? backup : null;
  const disabled = driveWorking ? ' disabled' : '';
  const driveButton = (action, label, style = 'secondary') =>
    `<button type="button" class="${style}" data-action="${action}"${disabled}>${label}</button>`;
  return `${heading('Google Drive backup')}<div class="settings-stack drive-stack">
    <section class="panel inset dashboard-card">
      <h2 class="drive-title">${googleMark} Google Drive</h2>
      ${driveAvailable ? `<p class="quiet">${email ? 'Destination · ' + safe(email) : 'Connect Google Drive for this browser session.'}</p>
        ${email ? driveButton('drive-disconnect', 'Disconnect this session', 'text') : driveButton('drive-connect',
          driveReady ? 'Connect Google Drive' : 'Load Google sign-in')}
        ` : '<p class="quiet">Open the HTTPS version of Jvy to connect Drive. You can save or open a backup file here and move it with Google Drive.</p>'}
    </section>
    <section class="panel inset dashboard-card">
      <h2>Back up your wallet</h2>
      <p class="quiet">Save a dated copy of this browser’s wallet.</p>
      ${email ? `<label class="check"><input id="drive-auto-backup" type="checkbox"${preferences.autoDriveEmail === email ? ' checked' : ''}${disabled}> Back up changed wallet data automatically</label>
      <p class="quiet">Uploads an unencrypted copy to this Drive account at most once a day while Jvy is open and Drive is connected.</p>` : ''}
      <div role="status" class="drive-status">${driveWorking ? `<progress aria-label="${safe(driveWorking)}"></progress><span>${safe(driveWorking)}</span>` :
        saved ? 'Last verified upload · ' + safe(date(saved.at)) : 'No verified Drive backup for this connection.'}</div>
      ${driveError ? `<p role="alert" class="error">${safe(driveError)} You can still download a backup file below.</p>` : ''}
      ${!email && preferences.autoDriveEmail ? '<p class="quiet">Reconnect the same Drive account to resume automatic backup.</p>' : ''}
      <div class="actions">${email ? driveButton('drive-upload-confirm', 'Back up to Drive', 'primary') : ''}
        ${button('export', 'Download backup', 'export')}${saved ? `<a class="text button-link" href="https://drive.google.com/open?id=${encodeURIComponent(saved.id)}" target="_blank" rel="noopener noreferrer">Open last backup in Drive</a>` : ''}</div>
    </section>
    <section class="panel inset dashboard-card">
      <h2>Restore a backup</h2>${syncState ?
        '<p class="quiet">This browser is linked. Open Jvy in a separate browser profile or a different browser, then choose Import data there. This keeps the linked wallet intact.</p>' :
        `<p class="quiet">Review a backup before replacing this browser’s wallet.</p>
        <div class="actions">${email ? driveButton('drive-list', 'Find backups on Drive') : ''}${driveButton('import', 'Choose backup file')}</div>`}
      ${!syncState && driveFiles ? `<div class="drive-files">${driveFiles.length ? driveFiles.map(file => `<button class="secondary" type="button" data-action="drive-restore" data-id="${safe(file.id)}"${disabled}>${safe(file.name)}</button>`).join('') :
        '<p class="quiet">No Jvy backups available to this connection. Download a backup from Drive and choose the file here.</p>'}</div>` : ''}
    </section>
  </div>`;
}

async function runDrive(message, operation, focusAction) {
  if (driveWorking) return;
  driveWorking = message;
  driveError = '';
  render();
  try {
    await operation();
  } catch (error) {
    driveError = error.message || 'Couldn’t reach Google Drive. Try again.';
    if (!driveAccount()) driveFiles = null;
  } finally {
    driveWorking = '';
    render();
    if (!editor.open) restoreFocus(focusAction);
  }
}

function reviewImport(preview, filename) {
  if (syncState) throw new Error('Open backups in a separate browser profile while this wallet is linked.');
  const receipts = nativeReceiptSummary(preview);
  dialog('Review backup', `<div class="record-body"><p>${safe(filename)}</p><dl>
    <dt>Accounts</dt><dd>${preview.accounts.length}</dd>
    <dt>Transactions</dt><dd>${preview.transactions.length}</dd>
    <dt>Web claims</dt><dd>${preview.claims.length}</dd>
    <dt>Claim attachments</dt><dd>${preview.claims.reduce((count, claim) => count + claim.evidence.length, 0)}</dd>
    <dt>Android receipts</dt><dd>${receipts.count}${receipts.count ? ` · ${fileSize(receipts.bytes)}` : ''}</dd>
    <dt>Need review</dt><dd>${preview.transactions.filter(row => row.needsReview).length}</dd>
    </dl>${hasWalletData(wallet) ? '<p>This replaces this browser’s wallet.</p>' : ''}
    <div class="actions"><button type="button" class="primary" data-action="confirm-import">Open backup</button>
    ${hasWalletData(wallet) ? button('backup-before-restore', 'Download current wallet', 'export') : ''}</div></div>`);
  pendingImport = preview;
}

function reportsView() {
  const summary = cashFlow(wallet);
  return `${heading('Reports')}<p class="quiet page-intro">Reports show posted income and spending across accounts, including accounts excluded from the wallet balance. Home’s date filter changes its cash flow, while current balances include all posted activity.</p>
    ${summary.size ? flowSummary(summary) : '<p class="quiet">Add transactions to see income and expenses.</p>'}`;
}

function render() {
  const [key, encoded] = location.hash.slice(1).split('/');
  route = key === 'backups' ? 'settings' : Object.hasOwn(destinations, key) ? key : 'overview';
  try { detail = encoded ? decodeURIComponent(encoded) : ''; } catch { detail = ''; }
  if (!['accounts', 'splits', 'claims'].includes(route)) detail = '';
  parentRoute = history.state?.parent && Object.hasOwn(destinations, history.state.parent) ? history.state.parent : '';
  if (nativeSource !== wallet.androidSource) {
    nativeSource = wallet.androidSource;
    native = importedData(nativeSource);
  }
  nav.hidden = Boolean(detail) || !pins.includes(route);
  document.body.classList.toggle('show-nav', !nav.hidden);
  nav.innerHTML = pins.map(key => {
    const [title, glyph] = destinations[key];
    const label = shortLabels[key] ?? title;
    return `<a href="${going(key)}" aria-label="${label}" title="${label}"${route === key ? ' aria-current="page"' : ''}>${icon(glyph)}<span>${label}</span></a>`;
  }).join('');
  const pages = {
    overview, accounts: accountsView, plan: () => hub(true), more: () => hub(false), activity, settings, drive: driveSettings,
    splits: () => claims('splits'), claims: () => claims('claims'),
    reports: reportsView,
    categories: () => `${heading('Categories')}<div class="snapshot-list">${wallet.categories.map(item => snapshotCard(item.name, '')).join('') || '<p class="quiet">No categories yet.</p>'}</div>`,
  };
  screen.innerHTML = pages[route] ? pages[route]() : snapshots(route);
  if (route === 'overview') screen.querySelector('header')?.insertAdjacentHTML('afterend', backupReminder());
  screen.setAttribute('aria-busy', 'false');
  status.classList.toggle('above-fab', Boolean(screen.querySelector('.fab')));
  if (route === 'overview') {
    const presets = screen.querySelector('.date-presets');
    const selected = presets?.querySelector('[aria-pressed="true"]');
    if (selected && selected.offsetLeft + selected.offsetWidth > presets.offsetLeft + presets.clientWidth) {
      presets.scrollLeft = selected.offsetLeft - presets.offsetLeft;
    }
  }
  if (route === 'activity') listActivity();
  if (route === 'claims' || route === 'splits') renderClaimResults();
}

function mayCloseEditor() {
  if (!editor.open || !editor.dataset.dirty) return true;
  return window.confirm('This form has unsaved changes. Close it?');
}

function dialog(title, content) {
  delete editor.dataset.dirty;
  editor.innerHTML = `<div class="dialog-head"><h2 id="editor-title">${title}</h2>
    <button type="button" class="icon-button" data-action="close" aria-label="Close">${icon('close')}</button></div>
    ${content}`;
  if (!editor.open) editor.showModal();
}

function openAccount(item) {
  const editing = Boolean(item);
  const canChangeCurrency = !item || !supportedAccountCurrency(item.currency, syncState?.base?.supportedCurrencies);
  dialog(editing ? 'Edit account' : 'New account', `<form data-form="account" data-id="${safe(item?.id)}">
    <label>Account name <input name="name" required maxlength="80" value="${safe(item?.name)}" placeholder="e.g. Cash"></label>
    <label>Currency code <input name="currency" required value="${safe(item?.currency ?? wallet.currency ?? '')}" pattern="[A-Za-z]{3}" maxlength="3" placeholder="e.g. AED" autocapitalize="characters"${canChangeCurrency ? '' : ' readonly'}></label>
    <label class="check"><input type="checkbox" name="included"${item?.includeInBalance === false ? '' : ' checked'}> Include in wallet balance</label>
    <button class="primary" type="submit">Save account</button></form>`);
}

function option(value, label, current) {
  return `<option value="${safe(value)}"${value === current ? ' selected' : ''}>${safe(label)}</option>`;
}
function accountOptions(current) {
  return wallet.accounts.map(item => option(item.id, item.name + ' · ' + item.currency, current)).join('');
}
function categoryOptions(current) {
  return wallet.categories.map(item => option(item.id, item.name, current)).join('');
}

function openTransaction(row, opening = false) {
  if (!wallet.accounts.length) { openAccount(); return; }
  const selected = row?.accountId ?? (route === 'accounts' ? detail : '');
  const when = row?.dateTime ?? Date.now();
  const time = new Date(when);
  const localTime = dateInput(time) + 'T' + [time.getHours(), time.getMinutes()].map(value => String(value).padStart(2, '0')).join(':');
  const kinds = [['EXPENSE', 'Expense'], ['INCOME', 'Income']];
  if (wallet.accounts.length > 1) kinds.push(['TRANSFER', 'Transfer']);
  dialog(opening ? 'Opening balance' : row ? 'Edit transaction' : 'New transaction', `<form data-form="transaction" data-id="${safe(row?.id)}">
    ${opening ? '<p class="quiet">Enter money you already held. It changes the account balance without counting as income in Reports.</p>' : ''}
    ${opening ? '<input type="hidden" name="kind" value="INCOME">' :
      `<label>Type <select name="kind">${kinds.map(([key, label]) => option(key, label, row?.type)).join('')}</select></label>`}
    <label>Account <select name="account">${accountOptions(selected)}</select></label>
    <label data-transfer>To account <select name="destination"><option value="">Choose an account</option>${accountOptions(row?.toAccountId)}</select></label>
    <label><span data-amount-label>Amount</span> <input name="amount" required inputmode="decimal" maxlength="18" value="${safe(row?.amount)}" placeholder="0.00"></label>
    <label data-transfer><span data-received-label>Amount received</span> <input name="received" inputmode="decimal" maxlength="18" value="${safe(row?.toAmount)}" placeholder="Same amount if left empty for the same currency"></label>
    <label>Title <input name="title" required maxlength="120" value="${safe(opening ? 'Adjust balance' : row?.title)}"${opening ? ' readonly' : ''}></label>
    <label>Category <select name="category"><option value="">Uncategorized</option>${categoryOptions(row?.categoryId)}</select></label>
    <label>Date and time <input name="date" type="datetime-local" required value="${localTime}"></label>
    <label>Notes (optional) <textarea name="notes" maxlength="2000">${safe(row?.description)}</textarea></label>
    <button class="primary" type="submit">Save transaction</button>
  </form>`);
  syncTransferFields(editor.querySelector('form'));
}

function syncTransferFields(form) {
  const transfer = form.elements.kind.value === 'TRANSFER';
  const from = account(form.elements.account.value);
  const to = account(form.elements.destination.value);
  form.querySelector('[data-amount-label]').textContent = transfer && from ? 'Amount sent · ' + from.currency : 'Amount';
  form.querySelector('[data-received-label]').textContent = transfer && to ? 'Amount received · ' + to.currency : 'Amount received';
  for (const field of form.querySelectorAll('[data-transfer]')) {
    field.hidden = !transfer;
    field.querySelector('input, select').disabled = !transfer;
  }
}

function openPeriod() {
  const dates = periodDates(period, customPeriod);
  const first = Number.isFinite(dates[0]) ? new Date(dates[0]) : new Date();
  dialog('Date range', `<form data-form="period">
    <div class="compact-grid"><label>Start date <input type="date" name="start" required value="${dateInput(first)}"></label>
    <label>End date <input type="date" name="end" required value="${dateInput(new Date(dates[1]))}"></label></div>
    <button class="primary" type="submit">Apply filter</button></form>`);
}

function openFilters() {
  const options = [['all', 'All transactions'], ['INCOME', 'Income'], ['EXPENSE', 'Expenses'], ['TRANSFER', 'Transfers'], ['scheduled', 'Scheduled']];
  dialog('Transaction filters', `<form data-form="filters">
    <div class="compact-grid"><label>Start date <input type="date" name="start" value="${safe(activityStart)}"></label>
    <label>End date <input type="date" name="end" value="${safe(activityEnd)}"></label></div>
    <label>Type <select name="type">${options.map(([key, label]) => option(key, label, filter)).join('')}</select></label>
    <label>Account <select name="account"><option value="">All accounts</option>${accountOptions(activityAccount)}</select></label>
    <label>Category <select name="category"><option value="">All categories</option>${categoryOptions(activityCategory)}</select></label>
    <div class="actions">${button('clear-filters', 'Clear filters', '', 'text')}<button class="primary" type="submit">Apply filter</button></div>
    </form>`);
}

let ordering = [];
let hiddenCards = [];

function openOrder(kind) {
  const isNav = kind === 'navigation';
  const items = isNav ? [...ordering, ...pinnable.filter(key => !ordering.includes(key))] : ordering;
  dialog(isNav ? 'Edit navigation' : 'Edit Home', `<div class="record-body">
    <p class="quiet">${isNav ? 'Choose up to five destinations. Home and More always stay available.' : 'Choose which cards to show and change their order.'}</p>
    <div class="order-list">${items.map(key => {
      const selected = ordering.includes(key);
      const index = ordering.indexOf(key);
      const title = isNav ? destinations[key][0] : key;
      const label = safe(title);
      const locked = isNav && ['overview', 'more'].includes(key);
      const checked = isNav ? selected : !hiddenCards.includes(key);
      const disabled = locked || (isNav && !selected && ordering.length === 5);
      return `<div class="order-row">
        <label class="check"><input type="checkbox" data-order-toggle="${label}" value="${safe(key)}"${checked ? ' checked' : ''}${disabled ? ' disabled' : ''}>${label}</label>
        ${selected ? iconButton('order-move', 'Move ' + label + ' up', 'up', `data-index="${index}" data-step="-1"${index === 0 ? ' disabled' : ''}`) +
          iconButton('order-move', 'Move ' + label + ' down', 'down', `data-index="${index}" data-step="1"${index === ordering.length - 1 ? ' disabled' : ''}`) : ''}
        </div>`;
    }).join('')}</div>
    <div class="actions">${button('order-reset', 'Restore defaults', '', 'text')}${button('order-save', 'Done', '', 'primary')}</div>
  </div>`);
  editor.dataset.order = kind;
}

function openRecord(id) {
  const row = wallet.transactions.find(item => item.id === id);
  if (!row) return;
  const posted = isPosted(row);
  const from = account(row.accountId);
  const to = account(row.toAccountId);
  dialog(safe(row.title), `<div class="record-body">
    ${from ? `<p class="amount">${format(minor(row.amount), from.currency)}</p>` : ''}
    <dl><dt>Account</dt><dd>${safe(from?.name ?? 'Missing account')}</dd>
      ${row.type === 'TRANSFER' ? `<dt>Destination</dt><dd>${safe(to?.name ?? 'Missing account')}</dd>` : ''}
      <dt>Status</dt><dd>${row.needsReview ? 'Needs review' : posted ? 'Posted' : 'Scheduled'}</dd>
      ${row.dateTime !== null ? `<dt>Date</dt><dd>${safe(date(row.dateTime))}</dd>` : ''}
    </dl>${row.description ? `<p class="record-note">${safe(row.description)}</p>` : ''}
    ${row.local ? `<div class="actions">
       <button type="button" class="secondary" data-action="edit" data-id="${safe(id)}">Edit</button>
       ${syncState && !syncState.webOwned ? '' : `<button type="button" class="text danger" data-action="delete-review" data-id="${safe(id)}">Delete</button>`}
    </div>` : '<p class="quiet">Imported record</p>'}
  </div>`);
}

async function persist(candidate, message) {
  if (!available || busy) return;
  busy = true;
  editor.querySelectorAll('button').forEach(button => button.disabled = true);
  try {
    walletRevision = await saveWallet(candidate, walletRevision);
    setWallet(candidate);
    if (pendingImport) {
      updatePreferences({ fileBackup: { stamp: walletStamp, at: Date.now() }, backupSnoozeUntil: 0,
        androidBackupOpenedAt: candidate.androidSource ? Date.now() : null });
      search = '';
      filter = 'all';
      activityAccount = activityStart = activityEnd = activityCategory = '';
      shown = 60;
      claimSearch = claimCategory = claimPayer = '';
    }
    pendingImport = null;
    editor.close();
    render();
    report(message);
  } catch (error) {
    const warning = document.createElement('p');
    warning.className = 'dialog-error';
    warning.setAttribute('role', 'alert');
    warning.textContent = 'The browser couldn’t save the wallet. Your previous data was kept.';
    if (error instanceof WalletChangedError) {
      warning.textContent = 'Another tab saved a newer wallet. Your draft is still open.';
      const form = editor.querySelector('form');
      if (form) {
        const copy = document.createElement('button');
        copy.type = 'button';
        copy.className = 'secondary';
        copy.textContent = 'Download draft';
        copy.onclick = () => {
          const entries = [...new FormData(form)].map(([key, value]) => [key, typeof value === 'string' ? value : value.name]);
          download(JSON.stringify({ form: form.dataset.form, entries }, null, 2), 'Jvy-unsaved-draft.json');
        };
        warning.append(document.createElement('br'), copy);
      }
    }
    editor.querySelector('.dialog-error')?.remove();
    editor.append(warning);
  } finally {
    busy = false;
    editor.querySelectorAll('button').forEach(button => button.disabled = false);
  }
}

function download(data, filename, type = 'application/json') {
  const url = URL.createObjectURL(new Blob([data], { type }));
  const link = Object.assign(document.createElement('a'), { href: url, download: filename });
  document.body.append(link);
  link.click();
  link.remove();
  setTimeout(() => URL.revokeObjectURL(url), 60000);
}

document.addEventListener('click', event => {
  const target = event.target.closest('[data-action]');
  if (event.target.closest('#skip')) { event.preventDefault(); screen.focus(); return; }
  if (!target || busy || !available || (driveWorking && target.dataset.action?.startsWith('drive-'))) return;
  const { action, id } = target.dataset;
  if (action === 'wallet-help') dialog('Wallet quick guide', `<div class="record-body">
    <dl>
      <dt>Start with money you already have</dt><dd>Open your account and enter an opening balance. It updates your balance without counting as income.</dd>
      <dt>Log a purchase</dt><dd>Open Transactions, add an expense, and choose the account that paid.</dd>
      <dt>Transfers</dt><dd>For different currencies, enter what left the first account and what arrived in the second.</dd>
      <dt>Backups and linked devices</dt><dd>A backup is a separate dated copy. Linked devices exchange ledger edits. Ask your Jvy host for a setup code, or ask the wallet owner for a one-time link code.</dd>
      <dt>Android receipt attachments</dt><dd>Opening an Android wallet backup keeps its optimized receipt images and original PDFs. Web backups preserve them, and you can download them read-only from the claim. Edit them in Android.</dd>
    </dl></div>`);
  if (action === 'sync-setup' && !syncState) {
    if (!wallet.currency || !wallet.accounts.length) {
      report('Add your first account before enabling sync.', true);
      return;
    }
    dialog('Set up sync', `<form data-form="sync-setup">
      <p>This browser will manage your linked devices. Ask the person who hosts Jvy for a wallet setup code. To join an existing wallet, use the link code from its owner instead.</p>
      <label>Device name <input name="name" required maxlength="80" value="My web wallet"></label>
      <label>Wallet setup code <input name="code" type="password" required maxlength="43" autocomplete="off"></label>
      <button class="primary" type="submit">Enable sync</button></form>`);
  }
  if (syncState?.owner && !syncStopped && ['sync-manage', 'sync-revoke', 'sync-invite'].includes(action)) {
    void manageBrowserLinks(action, id);
  }
  if (action === 'sync-link') {
    if (wallet.accounts.length || wallet.transactions.length || wallet.categories.length) {
      report('To keep this wallet, open Jvy in a different browser or a new browser profile and link there.', true);
      return;
    }
    dialog('Link browser', `<form data-form="sync-link">
      <label>Device name <input name="name" required maxlength="80" value="Web browser"></label>
      <label>Link code <input name="code" type="password" required maxlength="2048" autocomplete="off"></label>
      <button class="primary" type="submit">Link to wallet</button></form>`);
  }
  if (action === 'sync-now') void syncBrowser();
  if (action === 'sync-download-held' && syncState?.held?.length) {
    download(JSON.stringify(syncState.held, null, 2), 'Jvy-held-transaction-edits.json');
  }
  if (action === 'sync-resolve') openSyncConflicts();
  if (action === 'sync-unlink' && syncStopped) {
    busy = true;
    void saveWallet(wallet, walletRevision, null).then(revision => {
      walletRevision = revision;
      syncState = undefined;
      syncStopped = false;
      syncMessage = '';
    }).catch(() => report('Reload this tab before clearing the link.', true)).finally(() => { busy = false; render(); });
  }
  if (action === 'drive-connect') {
    if (!driveReady) void runDrive('Loading Google sign-in…', async () => {
      await prepareDrive();
      driveReady = true;
    }, 'drive-connect');
    else void runDrive('Connecting to Google Drive…', async () => {
      await connectDrive();
      autoBackupFailed = false;
    }, 'drive-upload-confirm').then(maybeAutoBackup);
  }
  if (action === 'drive-disconnect' && !driveWorking) {
    closeDriveSession();
    driveFiles = null;
    driveError = '';
    render();
    restoreFocus('drive-connect');
  }
  if (action === 'drive-upload-confirm' && driveAccount()) {
    dialog('Back up to Drive', `<div class="record-body">
      <p>Save an unencrypted copy of this browser’s wallet to ${safe(driveAccount())}. It includes your browser reimbursement evidence, imported Android receipt attachments, and original Android backup data, if present.</p>
      ${button('drive-upload', 'Back up to Drive', 'export', 'primary')}
    </div>`);
  }
  if (action === 'drive-upload') {
    editor.close();
    void runDrive('Uploading and verifying your backup…', async () => {
      await uploadCurrentBackup();
      autoBackupFailed = false;
    }, 'drive-upload-confirm');
  }
  if (action === 'drive-list') void runDrive('Finding backups…', async () => { driveFiles = await listDriveBackups(); }, 'drive-list');
  if (action === 'drive-restore') {
    const file = driveFiles?.find(item => item.id === id);
    if (file) void runDrive('Preparing backup review…', async () => {
      const bytes = await downloadDriveBackup(file, limit);
      if (route === 'drive' && !editor.open) reviewImport(readWalletFile(bytes), file.name);
    }, 'drive-list');
  }
  if (action === 'account' && (!syncState || syncState.base)) openAccount();
  if (action === 'edit-account') openAccount(account(detail));
  if (action === 'activity' || action === 'settings') navigate(action);
  if (action === 'account-history') {
    activityAccount = detail;
    activityStart = activityEnd = activityCategory = search = '';
    filter = 'all';
    navigate('activity');
  }
  if (action === 'period') { period = id; render(); restoreFocus('period', id); }
  if (action === 'period-dialog') openPeriod();
  if (action === 'toggle-accounts') { showAccounts = !showAccounts; render(); restoreFocus(action); }
  if (action === 'trend-values') { showTrend = !showTrend; render(); restoreFocus(action); }
  if (action === 'activity-filter') openFilters();
  if (action === 'clear-filters') {
    activityAccount = activityStart = activityEnd = activityCategory = '';
    filter = 'all';
    shown = 60;
    editor.close();
    render();
    restoreFocus('activity-filter');
  }
  if (action === 'new-claim') openClaim();
  if (action === 'edit-claim') {
    const item = wallet.claims.find(row => row.id === detail);
    if (item) openClaim(item);
  }
  if (action === 'claim-filter') openClaimFilters();
  if (action === 'clear-claim-filters') {
    claimPayer = claimCategory = '';
    editor.close();
    render();
    restoreFocus('claim-filter');
  }
  if (action === 'claim-export') claimExport();
  if (action === 'download-evidence' || action === 'rename-evidence') {
    const file = wallet.claims.find(row => row.id === detail)?.evidence.find(row => row.id === id);
    if (action === 'download-evidence') {
      if (file) {
        const bytes = Uint8Array.from(atob(file.data), char => char.charCodeAt(0));
        download(bytes, file.name, file.mime);
      } else {
        const receipt = wallet.nativeReceipts.find(row => row.claimId === detail && row.receiptId === id);
        if (receipt) download(decodeNativeReceipt(receipt), receipt.name, receipt.mime);
      }
    } else if (file) {
      dialog('Rename evidence', `<form data-form="rename-evidence" data-id="${safe(id)}">
        <label>File name <input required maxlength="120" name="name" value="${safe(file.name)}"></label>
        <button class="primary" type="submit">Save name</button></form>`);
    }
  }
  if (action === 'claim-open' || action === 'claim-completed') {
    claimCompleted = action === 'claim-completed';
    render();
    restoreFocus(action);
  }
  if (action === 'navigation' || action === 'customize') {
    const savedWidgets = preferences.widgets;
    const cardOrder = Array.isArray(savedWidgets) && savedWidgets.length === widgets.length &&
      widgets.every(item => savedWidgets.includes(item)) ? savedWidgets : widgets;
    ordering = [...(action === 'navigation' ? pins : cardOrder)];
    hiddenCards = Array.isArray(preferences.hiddenWidgets) ? [...preferences.hiddenWidgets] : [];
    openOrder(action);
  }
  if (action === 'order-reset') {
    ordering = [...(editor.dataset.order === 'navigation' ? defaultPins : widgets)];
    hiddenCards = [];
    openOrder(editor.dataset.order);
    restoreFocus(action, undefined, editor);
  }
  if (action === 'order-move') {
    const index = Number(target.dataset.index);
    const next = index + Number(target.dataset.step);
    [ordering[index], ordering[next]] = [ordering[next], ordering[index]];
    openOrder(editor.dataset.order);
    const controls = editor.querySelectorAll(`[data-index="${next}"]:not(:disabled)`);
    (Array.from(controls).find(control => control.dataset.step === target.dataset.step) ?? controls[0])?.focus();
  }
  if (action === 'order-save') {
    const navEditing = editor.dataset.order === 'navigation';
    if (navEditing) { pins = [...ordering]; updatePreferences({ pins }); }
    else updatePreferences({ widgets: [...ordering], hiddenWidgets: [...hiddenCards] });
    editor.close();
    render();
    restoreFocus(navEditing ? 'navigation' : 'customize');
  }
  if (action === 'back' && history.state?.parent) {
    event.preventDefault();
    history.back();
  }
  if (action === 'opening-balance') openTransaction(null, true);
  if (action === 'add' && (!syncState || syncState.base)) openTransaction();
  if (action === 'record') openRecord(id);
  if (action === 'edit') openTransaction(wallet.transactions.find(row => row.id === id && row.local));
  if (action === 'delete-review' && (!syncState || syncState.webOwned)) dialog('Delete transaction?', `<div class="record-body"><p>This removes the transaction from this browser.</p>
    <button type="button" class="primary" data-action="delete" data-id="${safe(id)}">Delete transaction</button></div>`);
  if (action === 'delete' && (!syncState || syncState.webOwned)) void persist({ ...wallet, transactions: wallet.transactions.filter(row => row.id !== id || !row.local) }, 'Transaction deleted.');
  if (action === 'close' && mayCloseEditor()) editor.close();
  if (action === 'more') { shown += 60; listActivity(); }
  if (action === 'import' && !syncState) input.click();
  if (action === 'confirm-import' && pendingImport) void persist(pendingImport, 'Backup opened.');
  if (action === 'export') startWalletDownload();
  if (action === 'backup-before-restore' && pendingImport && downloadWalletFile()) {
    const hint = document.createElement('p');
    hint.className = 'quiet';
    hint.setAttribute('role', 'status');
    hint.textContent = 'Check that the current wallet finished downloading before you open the backup.';
    if (!target.parentElement.nextElementSibling) target.parentElement.after(hint);
  }
  if (action === 'backup-download-confirm' && pendingBackupStamp) {
    updatePreferences({ fileBackup: { stamp: pendingBackupStamp, at: Date.now() } });
    editor.close();
    render();
    report('Backup marked as saved.');
  }
  if (action === 'backup-snooze') {
    updatePreferences({ backupSnoozeUntil: Date.now() + backupDay });
    render();
  }
  if (action === 'backup-protect') void navigator.storage.persist().then(granted => {
    storageStatus = granted ? 'Browser protection is enabled. Clearing site data can still erase the wallet.' :
      'This browser didn’t grant extra storage protection. Keep a backup file outside the browser.';
    if (route === 'settings') render();
  }).catch(() => { report('Storage protection is unavailable. You can still download a backup.', true); });
  if (action === 'original' && wallet.androidSource) download(wallet.androidSource, 'JvyWallet_Backup.json');
});

editor.addEventListener('cancel', event => { if (busy || !mayCloseEditor()) event.preventDefault(); });
editor.addEventListener('close', () => {
  if (!editor.open) {
    pendingImport = null;
    pendingBackupStamp = undefined;
  }
});

input.addEventListener('change', async () => {
  const file = input.files[0];
  input.value = '';
  if (!file || busy) return;
  busy = true;
  try {
    if (file.size > limit) throw new Error('Choose a backup under 64 MB.');
    reviewImport(readWalletFile(await file.arrayBuffer()), file.name);
  } catch (error) { report(error.message || 'Could not open this backup.', true); }
  finally { busy = false; }
});

document.addEventListener('input', event => {
  const field = event.target;
  if (field.closest('#editor form[data-form="account"], #editor form[data-form="transaction"], #editor form[data-form="claim"]')) {
    editor.dataset.dirty = 'true';
  }
  if (field.id === 'search') { search = field.value; shown = 60; listActivity(); }
  if (field.id === 'claim-search') { claimSearch = field.value; renderClaimResults(); }
});
document.addEventListener('change', event => {
  const field = event.target;
  if (field.id === 'chart-currency') { chartCurrency = field.value; render(); screen.querySelector('#chart-currency')?.focus(); }
  if (field.id === 'backup-exit-prompt') updatePreferences({ backupExitPrompt: field.checked });
  if (field.id === 'drive-auto-backup' && driveAccount()) {
    updatePreferences({ autoDriveEmail: field.checked ? driveAccount() : null });
    autoBackupFailed = false;
    if (field.checked) void maybeAutoBackup();
  }
  if (field.id === 'theme') updatePreferences({ theme: field.value });
  if (field.id === 'hide-balances') updatePreferences({ hideAmounts: field.checked });
  if (['kind', 'account', 'destination'].includes(field.name) && field.form?.dataset.form === 'transaction') syncTransferFields(field.form);
  if (field.hasAttribute('data-order-toggle')) {
    if (editor.dataset.order === 'navigation') {
      ordering = field.checked ? [...ordering, field.value] : ordering.filter(key => key !== field.value);
    } else {
      hiddenCards = field.checked ? hiddenCards.filter(key => key !== field.value) : [...hiddenCards, field.value];
    }
    openOrder(editor.dataset.order);
    Array.from(editor.querySelectorAll('[data-order-toggle]')).find(input => input.value === field.value)?.focus();
  }
});

function newId() {
  if (typeof crypto.randomUUID === 'function') return crypto.randomUUID();
  const bytes = crypto.getRandomValues(new Uint8Array(16));
  bytes[6] = (bytes[6] & 15) | 64;
  bytes[8] = (bytes[8] & 63) | 128;
  const hex = Array.from(bytes, byte => byte.toString(16).padStart(2, '0')).join('');
  return [hex.slice(0, 8), hex.slice(8, 12), hex.slice(12, 16), hex.slice(16, 20), hex.slice(20)].join('-');
}
function positiveAmount(text) {
  const amount = String(text ?? '').trim().replace(',', '.');
  if (!/^\d{1,12}(\.\d{1,4})?$/.test(amount) || minor(amount) <= 0n) throw new Error('Enter a positive amount with up to four decimal places.');
  return amount;
}
function restoreFocus(action, id, container = screen) {
  Array.from(container.querySelectorAll('[data-action]')).find(element => element.dataset.action === action &&
    (id === undefined || element.dataset.id === id))?.focus({ preventScroll: true });
}
function navigate(key, id) {
  if (!mayCloseEditor()) return;
  const href = going(key, id);
  if (href === location.hash) return;
  if (key === 'splits' || key === 'claims') {
    if (key !== route) { claimCompleted = false; claimSearch = claimCategory = claimPayer = ''; }
  }
  history.pushState({ parent: route }, '', href);
  render();
  window.scrollTo(0, 0);
  screen.focus({ preventScroll: true });
}

document.addEventListener('submit', async event => {
  const form = event.target;
  if (!form.dataset.form) return;
  event.preventDefault();
  if (busy || !available) return;
  const data = new FormData(form);
  try {
    const kind = form.dataset.form;
    if (kind === 'sync-setup') {
      if (syncState || !wallet.currency || !wallet.accounts.length) throw new Error('Add your first account before enabling sync.');
      const base = webLedger(wallet, { currency: wallet.currency, accounts: [], categories: [], transactions: [] }, true);
      // Validate the initial projection before consuming the setup code.
      const updated = walletWithLedger(wallet, base, true);
      busy = true;
      try {
        const credentials = { ...await registerBrowser(data.get('code'), data.get('name')), base };
        walletRevision = await saveWallet(updated, walletRevision, credentials);
        setWallet(updated);
        syncState = credentials;
        syncMessage = 'Sync enabled. Preparing the first upload.';
        editor.close();
        render();
      } finally { busy = false; }
      void syncBrowser();
      return;
    }
    if (kind === 'sync-link') {
      if (syncState || wallet.accounts.length || wallet.transactions.length || wallet.categories.length) {
        throw new Error('Link from an empty browser profile.');
      }
      busy = true;
      try {
        const credentials = await linkBrowser(data.get('code'), data.get('name'));
        walletRevision = await saveWallet(wallet, walletRevision, credentials);
        syncState = credentials;
        syncMessage = 'Linked. Waiting for the initial wallet.';
        editor.close();
        render();
      } finally { busy = false; }
      void syncBrowser();
      return;
    }
    if (kind === 'sync-resolve') { await syncBrowser(Object.fromEntries(data)); return; }
    if (kind === 'claim-filters') {
      claimPayer = data.get('payer');
      claimCategory = data.get('category');
      editor.close();
      render();
      restoreFocus('claim-filter');
      return;
    }
    if (kind === 'rename-evidence') {
      const fileName = evidenceName(data.get('name'));
      if (!fileName) throw new Error('Enter a file name.');
      const claims = wallet.claims.map(item => item.id !== detail ? item : {
        ...item, evidence: item.evidence.map(file => {
          if (file.id !== form.dataset.id) return file;
          return { ...file, name: namedEvidence(fileName, file.mime) };
        }),
      });
      void persist(normalizeWallet({ ...wallet, claims }), 'Evidence renamed.');
      return;
    }
    if (kind === 'claim') {
      const old = wallet.claims.find(row => row.id === form.dataset.id);
      const title = data.get('title').trim();
      const payer = data.get('payer').trim();
      if (!title || !payer) throw new Error('Enter a claim name and payer.');
      const amount = positiveAmount(data.get('amount'));
      const removed = data.getAll('remove');
      const existing = old?.evidence.filter(file => !removed.includes(file.id)) ?? [];
      const incoming = data.getAll('files').filter(file => file.size > 0);
      if (incoming.some(file => file.size > evidenceLimit)) throw new Error('Use images or PDFs under 8 MB each.');
      const occupied = wallet.claims.filter(item => item.id !== old?.id).reduce((total, item) => total + evidenceBytes(item.evidence), 0);
      if (existing.length + incoming.length > 20 || occupied + evidenceBytes(existing) +
          incoming.reduce((sum, file) => sum + Math.ceil(file.size / 3) * 3, 0) > totalEvidenceLimit) {
        throw new Error('Use up to 20 files per claim and 20 MB per web wallet.');
      }
      let evidence;
      busy = true;
      editor.querySelectorAll('button').forEach(button => button.disabled = true);
      try { evidence = [...existing, ...await Promise.all(incoming.map(file => readEvidence(file, newId())))]; }
      finally { busy = false; editor.querySelectorAll('button').forEach(button => button.disabled = false); }
      const item = { id: old?.id ?? newId(), title, payer, amount, currency: data.get('currency').trim().toUpperCase(),
        expenseDate: data.get('date'), status: data.get('status'), categoryId: data.get('category'), notes: data.get('notes'), evidence };
      const claims = [...wallet.claims.filter(row => row.id !== item.id), item];
      claimCompleted = item.status === 'received';
      void persist(normalizeWallet({ ...wallet, claims }), 'Claim saved.');
      return;
    }
    if (kind === 'period' || kind === 'filters') {
      const start = data.get('start');
      const end = data.get('end');
      if (start && end && start > end) throw new Error('Choose an end date on or after the start date.');
      if (kind === 'period') {
        period = 'custom';
        customPeriod = [start, end];
      } else {
        activityStart = start;
        activityEnd = end;
        filter = data.get('type');
        activityAccount = data.get('account');
        activityCategory = data.get('category');
        shown = 60;
      }
      editor.close();
      render();
      restoreFocus(kind === 'period' ? 'period-dialog' : 'activity-filter');
      return;
    }
    let next;
    if (kind === 'account') {
      const old = account(form.dataset.id);
      const nativeCodes = syncState?.base?.supportedCurrencies;
      const currency = old && supportedAccountCurrency(old.currency, nativeCodes) ? old.currency : data.get('currency').trim().toUpperCase();
      if (!supportedAccountCurrency(currency, nativeCodes)) throw new Error('Enter a supported currency code, such as AED or EUR.');
      if (!data.get('name').trim()) throw new Error('Enter an account name.');
      const item = { ...old, id: old?.id ?? newId(), name: data.get('name'), currency, includeInBalance: data.has('included') };
      next = normalizeWallet({ ...wallet, currency: wallet.currency ?? currency,
        accounts: old ? wallet.accounts.map(entry => entry.id === old.id ? item : entry) : [...wallet.accounts, item] });
    } else {
      const old = wallet.transactions.find(row => row.id === form.dataset.id && row.local);
      const type = data.get('kind');
      const from = account(data.get('account'));
      const to = type === 'TRANSFER' ? account(data.get('destination')) : null;
      const amount = positiveAmount(data.get('amount'));
      if (!from || (type === 'TRANSFER' && (!to || to.id === from.id))) throw new Error('Choose two different accounts for a transfer.');
      if (syncState && !syncState.webOwned && old && (old.type !== type || old.accountId !== from.id || old.toAccountId !== (to?.id ?? null))) {
        throw new Error('Change the accounts or transaction type on Android.');
      }
      const received = data.get('received')?.trim();
      if (to && from.currency !== to.currency && !received) {
        throw new Error('Enter the amount received in ' + to.currency + ' for this transfer.');
      }
      const toAmount = to ? !received && from.currency === to.currency ? amount : positiveAmount(received) : null;
      if (syncState && !syncState.webOwned && [amount, toAmount].some(value => value != null && minor(value) !== minor(Number(value)))) {
        throw new Error('Use an amount Android can store without losing precision.');
      }
      const dateTime = Date.parse(data.get('date'));
      if (!Number.isFinite(dateTime)) throw new Error('Enter a valid date and time.');
      if (!data.get('title').trim()) throw new Error('Enter a title.');
      const row = { id: old?.id ?? newId(), local: true, type, title: data.get('title'),
        description: data.get('notes'), accountId: from.id, toAccountId: to?.id, toAmount, amount, dateTime, categoryId: data.get('category') || null };
      next = normalizeWallet({ ...wallet, transactions: [...wallet.transactions.filter(item => item.id !== row.id), row] });
    }
    void persist(next, kind === 'account' ? 'Account saved. Open it in Accounts to enter money you already have.' : 'Transaction saved.');
  } catch (error) {
    let warning = form.querySelector('[role="alert"]');
    if (!warning) {
      warning = document.createElement('p');
      warning.className = 'error';
      warning.setAttribute('role', 'alert');
      form.prepend(warning);
    }
    warning.textContent = error.message;
  }
});

document.addEventListener('click', event => {
  const link = event.target.closest('a[href^="#"]');
  if (!link || event.defaultPrevented || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey ||
    link.id === 'skip' || link.dataset.action === 'back') return;
  const [key, id] = link.hash.slice(1).split('/');
  if (!Object.hasOwn(destinations, key)) return;
  if (link.closest('nav') && key === 'activity') {
    activityAccount = activityStart = activityEnd = activityCategory = search = '';
    filter = 'all';
  }
  event.preventDefault();
  navigate(key, id ? decodeURIComponent(id) : undefined);
});

window.addEventListener('hashchange', () => {
  if (!available) return;
  if (editor.open && !busy) {
    if (!mayCloseEditor()) {
      history.replaceState(history.state, '', going(route, detail || undefined));
      return;
    }
    editor.close();
  }
  render();
  screen.focus();
});

try {
  const saved = await loadWallet();
  walletRevision = saved.revision;
  walletStamp = saved.stamp;
  syncState = saved.sync;
  setWallet(saved.wallet ? normalizeWallet(saved.wallet) : blankWallet());
  render();
  if (import.meta.env.PROD && location.protocol !== 'file:' && 'serviceWorker' in navigator) {
    navigator.serviceWorker.register('./sw.js').catch(() => {});
  }
} catch {
  available = false;
  screen.setAttribute('aria-busy', 'false');
  screen.innerHTML = '<h1>Storage unavailable</h1><p>Allow site storage for Jvy and reopen it in a regular browser tab. Your backup file can be opened once storage is available.</p>';
}

if (syncAvailable) {
  setInterval(() => void syncBrowser(), 12000);
  window.addEventListener('online', () => void syncBrowser());
  document.addEventListener('visibilitychange', () => { if (!document.hidden) void syncBrowser(); });
  void syncBrowser();
}

window.addEventListener('storage', event => {
  if (event.key !== preferenceKey || !event.newValue) return;
  try {
    const next = JSON.parse(event.newValue);
    preferences = { ...preferences, driveBackup: next.driveBackup, fileBackup: next.fileBackup,
      backupSnoozeUntil: next.backupSnoozeUntil, backupExitPrompt: next.backupExitPrompt, autoDriveEmail: next.autoDriveEmail };
    refreshExitGuard();
    if (!editor.open && !busy && ['overview', 'settings', 'drive'].includes(route)) render();
  } catch { /* browser preferences may have been cleared */ }
});
window.addEventListener('online', () => void maybeAutoBackup());
document.addEventListener('visibilitychange', () => {
  if (!document.hidden) {
    refreshExitGuard();
    if (route === 'overview' && !editor.open && !busy) render();
    void maybeAutoBackup();
  }
});
setInterval(() => {
  refreshExitGuard();
  void maybeAutoBackup();
}, 60_000);
