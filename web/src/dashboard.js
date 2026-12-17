import { importedData, settlementMinor } from './imported.js';
import { isPosted, minor, money } from './wallet.js';
import { icon } from './icons.js';

export const periods = [['month','This month'], ['7','7d'], ['30','30d'], ['90','3m'], ['180','6m'], ['365','1y'], ['all','All time']];
export const widgets = ['Account summary', 'Balance trend', 'Where your money went', 'Recent activity'];
const palette = ['#43a491', '#a17bc6', '#dc846f', '#6a96cb', '#c79150', '#77818d'];

export function dateInput(date) {
  const pad = value => String(value).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}

export function periodDates(period, custom, now = new Date()) {
  const start = new Date(now.getFullYear(), now.getMonth(), now.getDate());
  const end = new Date(start);
  if (period === 'custom') return [+new Date(custom[0] + 'T00:00:00'), +new Date(custom[1] + 'T23:59:59.999')];
  if (period === 'month') start.setDate(1);
  else if (period === 'all') return [-Infinity, +now];
  else start.setDate(start.getDate() - (Number(period) - 1));
  end.setHours(23, 59, 59, 999);
  return [+start, +end];
}

function cashFlowAdjustments(wallet) {
  if (wallet.cashFlow) return {
    excluded: new Set(wallet.cashFlow.excluded ?? []),
    allocations: new Map(Object.entries(wallet.cashFlow.allocations ?? {}).flatMap(([id, value]) => {
      try { return [[id, minor(value)]]; } catch { return []; }
    })),
  };
  const source = importedData(wallet.androidSource);
  const excluded = new Set();
  const allocations = new Map();
  const transactions = new Map(wallet.transactions.map(row => [row.id, row]));
  const accounts = new Map(wallet.accounts.map(row => [row.id, row]));
  for (const record of Array.isArray(source.settlements) ? source.settlements : []) {
    for (const balance of Array.isArray(record?.balances) ? record.balances : []) {
      if (!balance) continue;
      for (const payment of Array.isArray(balance.payments) ? balance.payments : []) {
        if (!payment?.transactionId) continue;
        if (payment.allocated) {
          const amount = settlementMinor(payment.amount, record.currency);
          const deposit = transactions.get(payment.transactionId);
          if (amount != null && amount > 0n && deposit?.type === 'INCOME' &&
              accounts.get(deposit.accountId)?.currency === record.currency) {
            allocations.set(payment.transactionId, amount);
          }
        } else if (balance.to == null || record.kind === 'REIMBURSEMENT' && balance.from == null) {
          excluded.add(payment.transactionId);
        }
      }
    }
  }
  return { excluded, allocations };
}

export function cashFlow(wallet, start = -Infinity, end = Date.now(), accountId = null) {
  const accounts = new Map(wallet.accounts.map(item => [item.id, item]));
  const totals = new Map();
  const { excluded, allocations } = cashFlowAdjustments(wallet);
  for (const row of wallet.transactions) {
    if (row.needsReview || !isPosted(row) || row.type === 'TRANSFER' || excluded.has(row.id) ||
      row.title?.trim().toLowerCase() === 'adjust balance' ||
      row.dateTime < start || row.dateTime > end || (accountId && row.accountId !== accountId)) continue;
    const currency = accounts.get(row.accountId).currency;
    if (!totals.has(currency)) totals.set(currency, { income: 0n, expense: 0n, expenses: new Map(), days: new Map() });
    const totalsForCurrency = totals.get(currency);
    const key = row.type === 'INCOME' ? 'income' : 'expense';
    const posted = minor(row.amount);
    const allocation = key === 'income' ? allocations.get(row.id) : null;
    const amount = allocation != null && allocation <= posted ? posted - allocation : posted;
    totalsForCurrency[key] += amount;
    if (key === 'expense') {
      const expenses = totalsForCurrency.expenses;
      expenses.set(row.categoryId, (expenses.get(row.categoryId) ?? 0n) + amount);
    }
    const day = dateInput(new Date(row.dateTime));
    if (!totalsForCurrency.days.has(day)) totalsForCurrency.days.set(day, { income: 0n, expense: 0n });
    totalsForCurrency.days.get(day)[key] += amount;
  }
  return totals;
}

function chartDays(days, start, end) {
  if (!days.size) return [];
  const sorted = [...days].sort(([first], [second]) => first.localeCompare(second));
  const from = Number.isFinite(start) ? dateInput(new Date(start)) : sorted[0][0];
  const to = Number.isFinite(end) ? dateInput(new Date(end)) : sorted.at(-1)[0];
  const first = Date.parse(from);
  const span = (Date.parse(to) - first) / 86400000 + 1;
  if (!Number.isFinite(span) || span < 1) return [];
  const step = Math.max(1, Math.ceil(span / 90));
  const buckets = Array.from({ length: Math.ceil(span / step) }, () => ({ income: 0n, expense: 0n }));
  for (const [day, values] of sorted) {
    const bucket = buckets[Math.floor((Date.parse(day) - first) / (86400000 * step))];
    if (bucket) {
      bucket.income += values.income;
      bucket.expense += values.expense;
    }
  }
  return buckets;
}

export function trend(totals, currency, dates, format, showValues) {
  const buckets = chartDays(totals.days, ...dates);
  const max = buckets.reduce((upper, { income, expense }) => Math.max(upper, Number(income), Number(expense)), 1);
  function series(kind) {
    return buckets.map((point, index) => `${buckets.length < 2 ? 180 : index * 360 / (buckets.length - 1)},${115 - Number(point[kind]) / max * 100}`).join(' ');
  }
  return `<div class="chart-legend"><span class="income">━ Income</span><span class="expense">┄ Spent</span></div>
    ${buckets.length > 1 ? `<svg class="trend" viewBox="0 0 360 120" preserveAspectRatio="none" role="img" aria-label="Cash-flow trend in ${currency}">
      <path class="grid-lines" d="M0 15H360M0 65H360M0 115H360"/>
      <polyline class="trend-income" points="${series('income')}"/>
      <polyline class="trend-expense" points="${series('expense')}"/>
    </svg>` : '<p class="quiet">More dates are needed to show a trend.</p>'}
    <div class="metric"><span>Income</span><strong class="amount income">${format(totals.income, currency)}</strong></div>
    <div class="metric"><span>Spent</span><strong class="amount expense">${format(totals.expense, currency)}</strong></div>
    <button type="button" class="icon-button" data-action="trend-values" aria-expanded="${showValues}" aria-label="${showValues ? 'Hide' : 'View'} chart values">${icon(showValues ? 'up' : 'down')}</button>
    ${showValues ? `<ul class="chart-values">${[...totals.days].sort(([a], [b]) => b.localeCompare(a)).map(([day, values]) =>
      `<li><span>${day}</span><span class="amount income">${format(values.income, currency)}</span><span class="amount expense">${format(values.expense, currency)}</span></li>`).join('')}</ul>` : ''}`;
}

export function spending(totals, currency, categories, safe, format) {
  const ranked = [...totals.expenses].filter(([, total]) => total > 0n).sort(([, a], [, b]) => a > b ? -1 : a < b ? 1 : 0);
  const segments = ranked.map(([id, total], index) => {
    const category = categories.find(item => item.id === id);
    const tint = colorOf(category) || palette[index % palette.length];
    return { title: category?.name ?? 'Uncategorized', tint, total };
  });
  if (!segments.length) return '<p class="quiet">No spending in this period.</p>';
  const shown = segments.slice(0, 4);
  if (segments.length > 4) shown.push({ title: 'Other categories', tint: '#77818d', total: segments.slice(4).reduce((sum, item) => sum + item.total, 0n) });
  return `<div class="segment-bar" role="img" aria-label="${safe(shown.map(item => item.title + ' ' + Number(item.total * 100n / totals.expense) + '%').join(', '))}">
    ${shown.map(({ tint, total }) => `<span style="background:${tint};flex-grow:${Number(total) / Number(totals.expense)}"></span>`).join('')}</div>
    <ul class="segment-key">${shown.slice(0, 4).map(({ title, total, tint }) =>
      `<li><span class="swatch" style="--badge:${tint}"></span><span>${safe(title)}<strong class="amount">${format(total, currency)}</strong></span></li>`).join('')}</ul>
    ${shown.length > 4 ? `<p class="quiet">Other categories · ${format(shown[4].total, currency)}</p>` : ''}`;
}

export function colorOf(item) {
  return item?.color ? '#' + (item.color & 0xffffff).toString(16).padStart(6, '0') : '';
}

export function walletTotals(wallet, byAccount) {
  const totals = new Map();
  for (const item of wallet.accounts) {
    if (item.includeInBalance) totals.set(item.currency, (totals.get(item.currency) ?? 0n) + byAccount.get(item.id));
  }
  return totals;
}
