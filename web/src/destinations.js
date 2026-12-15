export const destinations = {
  overview: ['Home', 'home'],
  accounts: ['Accounts', 'accounts', 'See balances and transactions by account'],
  plan: ['Plan', 'plan'],
  worth: ['Net worth', 'worth', 'See assets and debts from your Android backup'],
  more: ['More', 'menu'],
  budgets: ['Budgets', 'budget', 'Give each spending category a sensible limit'],
  activity: ['Transactions', 'receipt', 'Search income, expenses, and transfers'],
  upcoming: ['Upcoming payments', 'plan', 'See bills and money coming in before they arrive'],
  splits: ['Bill splits', 'people', 'Share a bill and see who owes whom'],
  claims: ['Reimbursements', 'receipt', 'Track claims and money you expect back'],
  goals: ['Savings goals', 'flag', 'Set money aside for things that matter'],
  loans: ['Loans & money owed', 'loan', 'Review money you lend or borrow'],
  reports: ['Reports', 'reports', 'See income and expenses by currency'],
  categories: ['Categories', 'categories', 'See how your transactions are organized'],
  drive: ['Google Drive backup', 'export'],
  settings: ['Settings', 'settings', 'Appearance, privacy, import and export'],
};

export const defaultPins = ['overview', 'accounts', 'plan', 'worth', 'more'];
export const planning = ['budgets', 'upcoming', 'splits', 'claims', 'goals', 'loans'];
export const pinnable = [...defaultPins, ...planning, 'activity', 'reports', 'categories'];
export const shortLabels = { upcoming: 'Upcoming', splits: 'Splits', claims: 'Claims', goals: 'Goals', loans: 'Loans', activity: 'Activity' };

export function validPins(value) {
  if (!Array.isArray(value) || value.length > 5 || new Set(value).size !== value.length ||
    !value.includes('overview') || !value.includes('more') || !value.every(key => pinnable.includes(key))) return defaultPins;
  return value;
}
