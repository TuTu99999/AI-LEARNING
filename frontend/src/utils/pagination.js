export function pageInfo(total, requested = 1, size = 12) {
  const pages = Math.max(1, Math.ceil(total / size));
  const page = Math.max(1, Math.min(requested, pages));
  return { page, pages, start: (page - 1) * size, end: Math.min(page * size, total) };
}

export function pageNumbers(page, pages) {
  const values = [...new Set([1, page - 1, page, page + 1, pages])]
    .filter(value => value >= 1 && value <= pages).sort((a, b) => a - b);
  return values.flatMap((value, index) => index && value - values[index - 1] > 1 ? [`gap-${value}`, value] : [value]);
}
