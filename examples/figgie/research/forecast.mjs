import { MINUTE } from './data.mjs';
import { fit, quantile, classify, mean } from './model.mjs';

export const VARIANTS = ['prior', 'price', 'lob', 'combined'];
export const HOLDOUT_FRACTION = 0.15;
export const FLAT_QUANTILE = 1 / 3;
export const LAMBDAS = [0.001, 0.01, 0.1];
const vector = (s, variant) => variant === 'price' ? s.price : variant === 'lob' ? s.lob : [...s.price, ...s.lob];

// Multinomial logistic regression, train-standardized, L2 penalty on non-intercept weights.
export function fitSoftmax(train, variant, lambda, iterations = 150) {
  const n = train.length, xs = train.map(s => vector(s, variant)), d = xs[0].length, w = d + 1;
  const centers = new Float64Array(d), scales = new Float64Array(d);
  for (const x of xs) for (let j = 0; j < d; j++) centers[j] += x[j] / n;
  for (const x of xs) for (let j = 0; j < d; j++) scales[j] += (x[j] - centers[j]) ** 2 / n;
  for (let j = 0; j < d; j++) scales[j] = Math.sqrt(scales[j]) || 1;
  const X = new Float64Array(n * w);
  for (let i = 0; i < n; i++) {
    X[i * w] = 1;
    for (let j = 0; j < d; j++) X[i * w + j + 1] = (xs[i][j] - centers[j]) / scales[j];
  }
  const W = new Float64Array(3 * w), V = new Float64Array(3 * w), G = new Float64Array(3 * w);
  const labels = train.map(s => s.actual);
  const logits = new Float64Array(3), lr = 1.0, momentum = 0.9;
  for (let it = 0; it < iterations; it++) {
    G.fill(0);
    for (let i = 0; i < n; i++) {
      softmaxInto(W, X, i * w, w, logits);
      for (let c = 0; c < 3; c++) {
        const e = logits[c] - (labels[i] === c ? 1 : 0);
        for (let j = 0; j < w; j++) G[c * w + j] += e * X[i * w + j] / n;
      }
    }
    for (let c = 0; c < 3; c++) for (let j = 0; j < w; j++) {
      const k = c * w + j, g = G[k] + (j ? lambda * W[k] : 0);
      V[k] = momentum * V[k] - lr * 0.2 * g;
      W[k] += V[k];
    }
  }
  const row = new Float64Array(w), out = new Float64Array(3);
  return {
    predict(s) {
      const x = vector(s, variant);
      row[0] = 1;
      for (let j = 0; j < d; j++) row[j + 1] = (x[j] - centers[j]) / scales[j];
      softmaxInto(W, row, 0, w, out);
      return [out[0], out[1], out[2]];
    },
  };
}

function softmaxInto(W, X, offset, w, out) {
  let max = -Infinity;
  for (let c = 0; c < 3; c++) {
    let z = 0;
    for (let j = 0; j < w; j++) z += W[c * w + j] * X[offset + j];
    out[c] = z; if (z > max) max = z;
  }
  let sum = 0;
  for (let c = 0; c < 3; c++) { out[c] = Math.exp(out[c] - max); sum += out[c]; }
  for (let c = 0; c < 3; c++) out[c] /= sum;
}

export function labelSamples(samples, threshold) {
  return samples.map(s => ({ ...s, actual: classify(s.y, threshold) }));
}

export function priorProbabilities(train) {
  const counts = [1, 1, 1];
  for (const s of train) counts[s.actual]++;
  return counts.map(c => c / (train.length + 3));
}

export function trainModels(train, lambdas = {}) {
  const prior = priorProbabilities(train), models = {};
  models.prior = { predict: () => prior, mu: () => mean(train.map(s => s.y)) };
  const priorMu = mean(train.map(s => s.y));
  models.prior.mu = () => priorMu;
  for (const variant of VARIANTS.slice(1)) {
    const lambda = lambdas[variant] ?? 0.01;
    const classifier = fitSoftmax(train, variant, lambda), regressor = fit(train, variant);
    models[variant] = { predict: s => classifier.predict(s), mu: s => regressor.predict(s) };
  }
  return models;
}

export function scoreRows(rows) {
  const confusion = Array.from({ length: 3 }, () => [0, 0, 0]);
  const bins = Array.from({ length: 10 }, () => ({ n: 0, p: 0, hit: 0 }));
  let logLoss = 0, brier = 0, abs = 0, upDown = 0, upDownHit = 0;
  for (const r of rows) {
    const predicted = r.p.indexOf(Math.max(...r.p));
    confusion[r.actual][predicted]++;
    logLoss -= Math.log(Math.max(1e-12, r.p[r.actual]));
    for (let c = 0; c < 3; c++) brier += (r.p[c] - (r.actual === c ? 1 : 0)) ** 2;
    abs += Math.abs(r.y - r.mu);
    const bin = bins[Math.min(9, Math.floor(r.p[predicted] * 10))];
    bin.n++; bin.p += r.p[predicted]; bin.hit += predicted === r.actual ? 1 : 0;
    if (r.actual !== 1) { upDown++; if ((r.p[2] > r.p[0]) === (r.actual === 2)) upDownHit++; }
  }
  const rowSums = confusion.map(r => r[0] + r[1] + r[2]);
  const recall = confusion.map((r, i) => rowSums[i] ? r[i] / rowSums[i] : null);
  return {
    n: rows.length,
    accuracy: confusion.reduce((s, r, i) => s + r[i], 0) / rows.length,
    balancedAccuracy: recall.every(x => x !== null) ? mean(recall) : null,
    classRecall: recall, confusion, logLoss: logLoss / rows.length, brier: brier / rows.length, maeBps: abs / rows.length,
    directionAccuracy: upDown ? upDownHit / upDown : null, directionN: upDown,
    ece: bins.reduce((s, b) => s + (b.n ? b.n / rows.length * Math.abs(b.p / b.n - b.hit / b.n) : 0), 0),
  };
}

function dayBlocks(rows, minutes) {
  const size = Math.max(1440, minutes) * MINUTE, blocks = new Map();
  rows.forEach((r, i) => {
    const key = Math.floor(r.t / size);
    if (!blocks.has(key)) blocks.set(key, []);
    blocks.get(key).push(i);
  });
  return [...blocks.values()];
}

// Deterministic block bootstrap over calendar blocks (>= horizon long) of a per-row statistic mean.
export function blockBootstrap(values, blocks, draws = 1000, seed = 12345) {
  let state = seed >>> 0;
  const rand = () => { state = (Math.imul(state, 1664525) + 1013904223) >>> 0; return state / 2 ** 32; };
  const sums = blocks.map(b => b.reduce((s, i) => s + values[i], 0)), sizes = blocks.map(b => b.length);
  const stats = [];
  for (let d = 0; d < draws; d++) {
    let s = 0, n = 0;
    for (let k = 0; k < blocks.length; k++) { const j = Math.floor(rand() * blocks.length); s += sums[j]; n += sizes[j]; }
    stats.push(s / n);
  }
  return { estimate: values.reduce((a, b) => a + b, 0) / values.length, low: quantile(stats, 0.025), high: quantile(stats, 0.975), blocks: blocks.length };
}

export function uncertainty(rowsByVariant, minutes) {
  const prior = rowsByVariant.prior, blocks = dayBlocks(prior, minutes), out = {};
  const nll = r => -Math.log(Math.max(1e-12, r.p[r.actual]));
  for (const variant of VARIANTS.slice(1)) {
    const rows = rowsByVariant[variant];
    const lossGain = rows.map((r, i) => nll(prior[i]) - nll(r));
    const position = new Map(), dirHit = [];
    rows.forEach((r, i) => {
      if (r.actual === 1) return;
      position.set(i, dirHit.length);
      dirHit.push((r.p[2] > r.p[0]) === (r.actual === 2) ? 1 : 0);
    });
    const dirBlocks = blocks.map(b => b.filter(i => position.has(i)).map(i => position.get(i))).filter(b => b.length);
    out[variant] = {
      logLossGainVsPrior: blockBootstrap(lossGain, blocks),
      directionAccuracy: dirHit.length ? blockBootstrap(dirHit, dirBlocks) : null,
    };
  }
  return out;
}

export function ledgerRow(t, s, perVariant) {
  return [t, s.end, s.y.toFixed(3), s.actual,
    ...VARIANTS.flatMap(v => [...perVariant[v].p.map(x => x.toFixed(4)), perVariant[v].mu.toFixed(3)])].join(',');
}

export const LEDGER_HEADER = ['decision_time_ms', 'label_end_ms', 'actual_bps', 'actual_class',
  ...VARIANTS.flatMap(v => [`${v}_p_down`, `${v}_p_flat`, `${v}_p_up`, `${v}_mu_bps`])].join(',');

function predictRows(models, test) {
  const out = Object.fromEntries(VARIANTS.map(v => [v, []]));
  for (const s of test) for (const v of VARIANTS) out[v].push({ t: s.t, y: s.y, actual: s.actual, p: models[v].predict(s), mu: models[v].mu(s) });
  return out;
}

export function developmentFolds(samples, start, devEnd, minutes) {
  const span = devEnd - start, folds = [];
  for (const [i, [a, b]] of [[0.5, 0.7], [0.7, 0.85], [0.85, 1]].entries()) {
    const ts = start + span * a, te = i === 2 ? devEnd : start + span * b;
    const train = samples.filter(s => s.end < ts), test = samples.filter(s => s.t >= ts && s.t < te && s.end < devEnd);
    if (train.length >= Math.max(200, 8 * minutes / 5) && test.length >= 50) folds.push({ ts, te, train, test });
  }
  return folds;
}

// Choose each variant's ridge strength by pooled development log loss, then score the protected holdout once.
export function forecastHorizon(samples, label, minutes, start, end, { onLedger } = {}) {
  const holdoutStart = start + (end - start) * (1 - HOLDOUT_FRACTION);
  const folds = developmentFolds(samples, start, holdoutStart, minutes);
  if (!folds.length) return { label, minutes, status: 'insufficient-data' };
  const lambdaLoss = Object.fromEntries(VARIANTS.slice(1).map(v => [v, {}]));
  const devRows = Object.fromEntries(VARIANTS.map(v => [v, []]));
  const foldInfo = [];
  for (const lambda of LAMBDAS) {
    for (const fold of folds) {
      const threshold = quantile(fold.train.map(s => Math.abs(s.y)), FLAT_QUANTILE);
      const train = labelSamples(fold.train, threshold), test = labelSamples(fold.test, threshold);
      const models = trainModels(train, Object.fromEntries(VARIANTS.slice(1).map(v => [v, lambda])));
      const rows = predictRows(models, test);
      for (const v of VARIANTS.slice(1)) (lambdaLoss[v][lambda] ??= []).push(...rows[v]);
      if (lambda === LAMBDAS[1]) {
        for (const v of VARIANTS) devRows[v].push(...rows[v]);
        foldInfo.push({ testStart: new Date(fold.ts).toISOString(), testEnd: new Date(fold.te).toISOString(), trainN: train.length, testN: test.length, thresholdBps: threshold });
      }
    }
  }
  const chosen = {};
  for (const v of VARIANTS.slice(1)) {
    const scored = LAMBDAS.map(l => [l, scoreRows(lambdaLoss[v][l]).logLoss]);
    chosen[v] = scored.reduce((a, b) => b[1] < a[1] ? b : a)[0];
  }
  const train = samples.filter(s => s.end < holdoutStart), test = samples.filter(s => s.t >= holdoutStart);
  if (train.length < 200 || test.length < 50) return { label, minutes, status: 'insufficient-holdout' };
  const threshold = quantile(train.map(s => Math.abs(s.y)), FLAT_QUANTILE);
  const models = trainModels(labelSamples(train, threshold), chosen);
  const labeled = labelSamples(test, threshold), held = predictRows(models, labeled);
  if (onLedger) labeled.forEach((s, i) => onLedger(ledgerRow(s.t, s, Object.fromEntries(VARIANTS.map(v => [v, held[v][i]])))));
  const summarize = rows => Object.fromEntries(VARIANTS.map(v => [v, scoreRows(rows[v])]));
  const dev = summarize(devRows), holdout = summarize(held);
  const devBest = VARIANTS.reduce((a, b) => dev[b].logLoss < dev[a].logLoss ? b : a);
  return {
    label, minutes, status: 'ok', chosenLambda: chosen, devBestByLogLoss: devBest,
    holdout: { start: new Date(holdoutStart).toISOString(), end: new Date(end).toISOString(), trainN: train.length, testN: test.length, thresholdBps: threshold, priorProbabilities: priorProbabilities(labelSamples(train, threshold)) },
    development: { folds: foldInfo, variants: dev },
    holdoutVariants: holdout, holdoutUncertainty: uncertainty(held, minutes),
  };
}
