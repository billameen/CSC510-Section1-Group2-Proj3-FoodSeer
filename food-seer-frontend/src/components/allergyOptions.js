// Common allergens offered as suggestions in the report forms. People can
// still type any allergen; the backend understands plurals and synonyms.
export const ALLERGEN_SUGGESTIONS = [
  'Peanuts',
  'Tree nuts',
  'Milk',
  'Eggs',
  'Fish',
  'Shellfish',
  'Wheat',
  'Gluten',
  'Soy',
  'Sesame',
  'Mustard',
  'Sulfites',
];

// Diets a customer can save next to their allergies. The backend expands each
// one into the allergens it rules out (VEGAN: meat, poultry, fish, shellfish,
// milk and eggs; VEGETARIAN: the meats and fish), so the pages only offer them.
// They are not in the shared allergen list, so staff can't tag a dish with one.
export const DIET_OPTIONS = ['VEGAN', 'VEGETARIAN'];

// Splits a saved "PEANUTS, VEGAN" string into the upper-case list the
// checkboxes use. Display only: the backend decides what is safe.
export const parseSavedRestrictions = (saved) =>
  (saved || '')
    .split(',')
    .map((item) => item.trim().toUpperCase())
    .filter((item) => item.length > 0);

// Formats a backend date-time such as "2026-10-12T11:00:00" for display.
export const formatDateTime = (value) => {
  if (!value) {
    return '';
  }
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) {
    return value;
  }
  return date.toLocaleString();
};

// Turns a Date into the "YYYY-MM-DDTHH:mm" text a datetime-local input uses.
export const toDateTimeInputValue = (date) => {
  const pad = (number) => String(number).padStart(2, '0');
  const year = date.getFullYear();
  const month = pad(date.getMonth() + 1);
  const day = pad(date.getDate());
  const hours = pad(date.getHours());
  const minutes = pad(date.getMinutes());
  return `${year}-${month}-${day}T${hours}:${minutes}`;
};
