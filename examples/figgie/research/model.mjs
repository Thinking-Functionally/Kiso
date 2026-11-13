export const mean = xs => xs.reduce((a, b) => a + b, 0) / xs.length;
export function quantile(xs, p) {
  if (!xs.length) throw new Error('Quantile requires observations');
  const s = [...xs].sort((a, b) => a - b);
  return s[Math.floor((s.length - 1) * p)];
}
export const classify = (y, threshold) => y < -threshold ? 0 : y > threshold ? 2 : 1;
const vector = (s, variant) => variant === 'price' ? s.price : variant === 'lob' ? s.lob : [...s.price, ...s.lob];

export function solve(matrix, target) {
  const n = target.length, a = matrix.map((r, i) => [...r, target[i]]);
  for (let k = 0; k < n; k++) {
    let pivot = k;
    for (let i = k + 1; i < n; i++) if (Math.abs(a[i][k]) > Math.abs(a[pivot][k])) pivot = i;
    [a[k], a[pivot]] = [a[pivot], a[k]];
    if (Math.abs(a[k][k]) < 1e-12) throw new Error('Singular regression matrix');
    const scale = a[k][k];
    for (let j = k; j <= n; j++) a[k][j] /= scale;
    for (let i = 0; i < n; i++) {
      if (i === k) continue;
      const factor = a[i][k];
      for (let j = k; j <= n; j++) a[i][j] -= factor * a[k][j];
    }
  }
  return a.map(r => r[n]);
}

export function fit(train, variant, ridge = 0.01) {
  if (!train.length) throw new Error('Cannot train on empty data');
  const xs = train.map(s => vector(s, variant)), d = xs[0].length;
  const centers = Array(d).fill(0), scales = Array(d).fill(0);
  for (const x of xs) for (let j = 0; j < d; j++) centers[j] += x[j] / xs.length;
  for (const x of xs) for (let j = 0; j < d; j++) scales[j] += (x[j] - centers[j]) ** 2 / xs.length;
  for (let j = 0; j < d; j++) scales[j] = Math.sqrt(scales[j]) || 1;
  const transform = x => [1, ...x.map((v, j) => (v - centers[j]) / scales[j])];
  const a = Array.from({ length: d + 1 }, () => Array(d + 1).fill(0)), b = Array(d + 1).fill(0);
  for (let i = 0; i < xs.length; i++) {
    const x = transform(xs[i]);
    for (let j = 0; j <= d; j++) {
      b[j] += x[j] * train[i].y / xs.length;
      for (let k = 0; k <= d; k++) a[j][k] += x[j] * x[k] / xs.length;
    }
  }
  for (let j = 1; j <= d; j++) a[j][j] += ridge;
  const beta = solve(a, b);
  const predict = s => transform(vector(s, variant)).reduce((sum, x, j) => sum + x * beta[j], 0);
  const sigma = Math.max(1e-6, Math.sqrt(mean(train.map(s => (s.y - predict(s)) ** 2))));
  return { predict, sigma, centers, scales, beta };
}
