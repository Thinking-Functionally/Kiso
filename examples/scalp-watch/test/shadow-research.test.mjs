import assert from 'node:assert/strict';
import { mkdtemp, readFile, rm, writeFile } from 'node:fs/promises';
import { join } from 'node:path';
import { after, test } from 'node:test';
import { fileURLToPath, pathToFileURL } from 'node:url';
import { compile } from '@thinking-functionally/kiso/compiler';

async function loadShadowResearch() {
  const directory = await mkdtemp(fileURLToPath(new URL('../.shadow-research-test-', import.meta.url)));
  const source = await readFile(new URL('../src/shadow_research.cljs', import.meta.url), 'utf8');
  await writeFile(
    join(directory, 'shadow-research.mjs'),
    compile(source, { filename: 'scalp-watch/shadow_research.cljs' }).code,
  );
  const module = await import(`${pathToFileURL(join(directory, 'shadow-research.mjs')).href}?${Date.now()}`);
  return {
    module,
    directory,
  };
}

const loaded = await loadShadowResearch();
const shadowModule = loaded.module;
after(async () => rm(loaded.directory, { recursive: true, force: true }));

function normalizeShadowResearch(input) {
  return JSON.parse(shadowModule.normalize_json(JSON.stringify(input)));
}

function shadowResearch(input) {
  return JSON.parse(shadowModule.research_json(JSON.stringify(input)));
}

function summarizePositions(positions) {
  return JSON.parse(shadowModule.research_json(JSON.stringify({
    datasets: [],
    baseline: { positions },
    options: {
      shadowResearch: {
        parity: false,
        costs: false,
        'reference-orb': false,
        statistics: true,
        bootstrapSamples: 10,
        'early-close': false,
      },
    },
  }))).statistics.baseline;
}

function session(day, { earlyTarget = false } = {}) {
  const bars = [];
  for (let minute = 570; minute < 960; minute += 1) {
    const opening = minute < 575;
    let open = opening ? 100 : 102;
    let close = opening ? 101 : 103;
    let high = Math.max(open, close);
    let low = Math.min(open, close);
    if (minute === 579 || (earlyTarget && minute === 800)) {
      high = 110;
      close = 109;
    }
    if (minute === 780) {
      open = 103;
      close = 104;
      high = 104;
      low = 103;
    }
    bars.push({ time: `${day}T${minute}:00`, minute, open, high, low, close, volume: 100 });
  }
  return { symbol: 'NVDA.US', day, bars };
}

test('shadow modules can be enabled independently', () => {
  const config = normalizeShadowResearch({
    shadowResearch: {
      parity: false,
      costs: true,
      referenceOrb: false,
      statistics: true,
      earlyClose: false,
    },
  });
  assert.deepEqual(config.enabled, {
    parity: false,
    costs: true,
    'reference-orb': false,
    statistics: true,
    'early-close': false,
    optimization: true,
    'paper-findings': true,
    'fixed-index-microstructure': true,
    'dynamic-exits': false,
    'entry-confirmation': false,
    'index-regime-exits': false,
    'baseline-improvements': false,
    'baseline-tail-close': false,
  });
});

test('reference ORB follows first-five-minute direction and verifies parity', () => {
  const result = shadowResearch({
    datasets: [session('2026-11-20')],
    baseline: { days: 1, signals: 0, positions: [] },
    options: {
      shadowResearch: {
        parity: true,
        costs: false,
        'reference-orb': true,
        statistics: false,
        'early-close': false,
      },
    },
  });
  assert.equal(result.parity.ok, true);
  assert.equal(result.parity.checked, 3);
  const trade = result.referenceOrb['target-2R'].positions[0];
  assert.equal(trade.side, 'long');
  assert.equal(trade.signalMinute, 575);
  assert.equal(trade.entry, 102);
  assert.equal(trade.stop, 100);
  assert.equal(trade.reason, 'target');
  assert.equal(trade.r, 2);
});

test('cost sensitivity charges entry and exit relative to risk', () => {
  const result = shadowResearch({
    datasets: [],
    baseline: {
      days: 1,
      positions: [{ signal: { price: 100, stop: 98 }, r: 2 }],
    },
    options: {
      shadowResearch: {
        parity: false,
        costs: true,
        costBps: [0, 20],
        'reference-orb': false,
        statistics: false,
        'early-close': false,
      },
    },
  });
  assert.equal(result.costs[0].summary.averageR, 2);
  assert.equal(result.costs[1].summary.averageR, 1.8);
});

test('early-close policy caps reference ORB exits at the configured minute', () => {
  const result = shadowResearch({
    datasets: [session('2026-11-27', { earlyTarget: true })],
    baseline: { positions: [] },
    options: {
      shadowResearch: {
        parity: true,
        costs: false,
        'reference-orb': true,
        referenceTargets: [10],
        statistics: false,
        'early-close': true,
      },
    },
  });
  const trade = result.referenceOrb['target-10R'].positions[0];
  assert.equal(trade.reason, 'close');
  assert.equal(trade.exitMinute, 779);
  assert.deepEqual(result.earlyClose, [{
    day: '2026-11-27',
    closeMinute: 780,
    sessions: 1,
  }]);
});

test('statistics expose expectancy, drawdown, streak, bootstrap, and permutation', () => {
  const positions = [{ r: -1 }, { r: -0.5 }, { r: 2 }];
  assert.equal(summarizePositions(positions).maximumDrawdownR, -1.5);
  assert.equal(summarizePositions(positions).longestLossRun, 2);
  const result = shadowResearch({
    datasets: [],
    baseline: { positions },
    options: {
      shadowResearch: {
        parity: false,
        costs: false,
        'reference-orb': false,
        statistics: true,
        bootstrapSamples: 20,
        'early-close': false,
      },
    },
  });
  assert.equal(result.statistics.baseline.trades, 3);
  assert.equal(result.statistics.baseline.bootstrapExpectancy95.length, 2);
  assert.ok(Number.isFinite(result.statistics.baseline.permutationP));
});

test('optimization research returns attribution and independent shadow sweeps', () => {
  const dataset = session('2026-11-20');
  const position = {
    day: '2026-11-20',
    reason: 'close',
    r: 0.5,
    signal: {
      symbol: 'NVDA.US',
      side: 'long',
      minute: 585,
      time: '2026-11-20T09:45:00-05:00',
      price: 103,
      stop: 100,
      risk: 3,
      orh: 101,
      orl: 100,
      vwap: 102,
      'vol-ratio': 2.2,
    },
  };
  const result = shadowResearch({
    datasets: [dataset],
    baseline: { positions: [position] },
    options: {
      shadowResearch: {
        parity: false,
        costs: false,
        'reference-orb': false,
        statistics: false,
        'early-close': false,
        optimization: true,
      },
    },
  }).optimization;
  assert.equal(result.attribution.side[0].key, 'long');
  assert.equal(result.entrySweep.length, 6);
  assert.equal(result.exitSweep.length, 8);
  assert.equal(result.liquidityQuartiles.length, 1);
  assert.ok(Array.isArray(result.walkForward));
});

test('walk-forward returns one rolling 10/5 window per available period', () => {
  const positions = Array.from({ length: 15 }, (_, index) => ({
    reason: 'close',
    r: index % 2 ? 1 : -0.5,
    signal: {
      symbol: 'NVDA.US',
      side: 'long',
      time: `2026-11-${String(index + 1).padStart(2, '0')}T09:45:00-05:00`,
    },
  }));
  const result = shadowResearch({
    datasets: [],
    baseline: { positions },
    options: {
      shadowResearch: {
        parity: false,
        costs: false,
        'reference-orb': false,
        statistics: false,
        'early-close': false,
        optimization: true,
      },
    },
  }).optimization;
  assert.equal(result.walkForward.length, 1);
  assert.equal(result.walkForward[0].train.trades, 10);
  assert.equal(result.walkForward[0].validation.trades, 5);
});

test('dynamic exits use VWAP invalidation instead of a fixed 2R target', () => {
  const dataset = {
    symbol: 'XYZ100.US',
    day: '2026-12-03',
    bars: [
      { minute: 570, time: '2026-12-03T09:30:00', high: 100, low: 100, close: 100, volume: 100 },
      { minute: 585, time: '2026-12-03T09:45:00', high: 110, low: 109, close: 110, volume: 100 },
      { minute: 586, time: '2026-12-03T09:46:00', high: 103, low: 102, close: 101, volume: 100 },
    ],
  };
  const position = {
    day: dataset.day,
    reason: 'close',
    r: 0.1,
    signal: {
      symbol: dataset.symbol,
      side: 'long',
      minute: 585,
      price: 110,
      stop: 100,
      target: 130,
      risk: 10,
      orh: 100,
      orl: 99,
    },
  };
  const result = shadowResearch({
    datasets: [dataset],
    baseline: { positions: [position] },
    options: {
      shadowResearch: {
        parity: false,
        costs: false,
        'reference-orb': false,
        statistics: false,
        'early-close': false,
        optimization: false,
        'paper-findings': false,
        'fixed-index-microstructure': false,
        dynamicExits: true,
      },
    },
  });
  assert.equal(result.dynamicExits['vwap-flip'].positions[0].reason, 'vwap-flip');
  assert.equal(result.dynamicExits['vwap-flip'].positions[0].exitMinute, 586);
  assert.equal(result.dynamicExits['vwap-flip'].positions[0].target, undefined);
});

test('dynamic exits reclaim the broken opening-range boundary', () => {
  const dataset = {
    symbol: 'SP500.US',
    day: '2026-12-03',
    bars: [
      { minute: 570, time: '2026-12-03T09:30:00', high: 101, low: 99, close: 100, volume: 100 },
      { minute: 585, time: '2026-12-03T09:45:00', high: 112, low: 109, close: 110, volume: 100 },
      { minute: 586, time: '2026-12-03T09:46:00', high: 102, low: 98, close: 99, volume: 100 },
    ],
  };
  const position = {
    day: dataset.day,
    reason: 'close',
    r: 0.5,
    signal: {
      symbol: dataset.symbol,
      side: 'long',
      minute: 585,
      price: 110,
      stop: 90,
      risk: 20,
      orh: 101,
      orl: 99,
    },
  };
  const result = shadowResearch({
    datasets: [dataset],
    baseline: { positions: [position] },
    options: { shadowResearch: {
      parity: false,
      costs: false,
      'reference-orb': false,
      statistics: false,
      'early-close': false,
      optimization: false,
      'paper-findings': false,
      'fixed-index-microstructure': false,
      dynamicExits: true,
    } },
  });
  assert.equal(result.dynamicExits['or-reclaim'].positions[0].reason, 'or-reclaim');
  assert.equal(result.dynamicExits['or-reclaim'].positions[0].exitMinute, 586);
  assert.equal(result.dynamicExits['or-reclaim'].positions[0].target, undefined);
});

test('dynamic exits react to a MACD histogram direction flip', () => {
  const bars = Array.from({ length: 31 }, (_, index) => ({
    minute: 570 + index,
    time: `2026-12-03T${Math.floor((570 + index) / 60)}:${(570 + index) % 60}:00`,
    open: 100 + index,
    high: 101 + index,
    low: 99 + index,
    close: 100 + index,
    volume: 100,
  }));
  bars[30].close = 70;
  bars[30].open = 130;
  bars[30].high = 130;
  bars[30].low = 69;
  const dataset = { symbol: 'XYZ100.US', day: '2026-12-03', bars };
  const position = {
    day: dataset.day,
    reason: 'close',
    r: 0.2,
    signal: {
      symbol: dataset.symbol,
      side: 'long',
      minute: 599,
      price: 129,
      stop: 50,
      risk: 79,
      orh: 128,
      orl: 99,
    },
  };
  const result = shadowResearch({
    datasets: [dataset],
    baseline: { positions: [position] },
    options: { shadowResearch: {
      parity: false,
      costs: false,
      'reference-orb': false,
      statistics: false,
      'early-close': false,
      optimization: false,
      'paper-findings': false,
      'fixed-index-microstructure': false,
      dynamicExits: true,
    } },
  });
  assert.equal(result.dynamicExits['macd-flip'].positions[0].reason, 'macd-flip');
  assert.equal(result.dynamicExits['macd-flip'].positions[0].exitMinute, 600);
});

test('dynamic trailing stop activates only after a half-R gain', () => {
  const dataset = {
    symbol: 'XYZ100.US',
    day: '2026-12-03',
    bars: [
      { minute: 585, time: '2026-12-03T09:45:00', high: 102, low: 99, close: 100, volume: 100 },
      { minute: 586, time: '2026-12-03T09:46:00', high: 105, low: 101, close: 105, volume: 100 },
      { minute: 587, time: '2026-12-03T09:47:00', high: 106, low: 104, close: 106, volume: 100 },
      { minute: 588, time: '2026-12-03T09:48:00', high: 104, low: 100, close: 100, volume: 100 },
    ],
  };
  const position = {
    day: dataset.day,
    reason: 'close',
    r: 0,
    signal: {
      symbol: dataset.symbol,
      side: 'long',
      minute: 585,
      price: 100,
      stop: 90,
      risk: 10,
      orh: 99,
      orl: 98,
    },
  };
  const result = shadowResearch({
    datasets: [dataset],
    baseline: { positions: [position] },
    options: { shadowResearch: {
      parity: false, costs: false, 'reference-orb': false, statistics: false,
      'early-close': false, optimization: false, 'paper-findings': false,
      'fixed-index-microstructure': false, dynamicExits: true,
    } },
  });
  const trailing = result.dynamicExits['trailing-half-r'].positions[0];
  assert.equal(trailing.reason, 'trailing-stop');
  assert.equal(trailing.exitMinute, 588);
  assert.equal(trailing.exitPrice, 101);
  assert.equal(trailing.r, 0.1);
});

test('entry confirmation matrix isolates volume, VWAP slope and candle strength', () => {
  const dataset = {
    symbol: 'XYZ100.US',
    day: '2026-12-10',
    bars: [
      { minute: 582, high: 100.2, low: 99.8, close: 99.9, volume: 50 },
      { minute: 583, high: 100.4, low: 99.9, close: 100.1, volume: 50 },
      { minute: 584, high: 100.6, low: 100.0, close: 100.2, volume: 50 },
      { minute: 585, high: 101.0, low: 100.0, close: 100.9, volume: 100 },
    ],
  };
  const position = {
    day: dataset.day,
    reason: 'close',
    r: 0.2,
    signal: {
      symbol: dataset.symbol,
      side: 'long',
      minute: 585,
      time: `${dataset.day}T09:45:00`,
      price: 100.9,
      stop: 100,
      risk: 0.9,
      'vol-ratio': 2.1,
    },
  };
  const result = shadowResearch({
    datasets: [dataset],
    baseline: { positions: [position] },
    options: { shadowResearch: {
      parity: false, costs: true, costBps: [0, 2], 'reference-orb': false,
      statistics: false, 'early-close': false, optimization: false,
      'paper-findings': false, 'fixed-index-microstructure': false,
      'dynamic-exits': false, 'entry-confirmation': true,
    } },
  });
  const variants = result.entryConfirmation.variants;
  assert.equal(variants.find((item) => item.name === 'V+S+C').gross.trades, 1);
  assert.equal(variants.find((item) => item.name === 'short-only-S+C').gross.trades, 0);
  assert.equal(variants.find((item) => item.name === 'V+S+C').costs[1].costBps, 2);
});

test('baseline improvements filter cost-inefficient risk without mutating baseline', () => {
  const positions = [
    {
      signal: { symbol: 'AAPL.US', side: 'long', price: 100, stop: 99.9, minute: 600 },
      reason: 'close',
      r: 0.2,
    },
    {
      signal: { symbol: 'MSFT.US', side: 'short', price: 200, stop: 202, minute: 601 },
      reason: 'close',
      r: 0.3,
    },
  ];
  const result = shadowResearch({
    datasets: [],
    baseline: { positions },
    options: {
      shadowResearch: {
        parity: false,
        costs: false,
        'reference-orb': false,
        statistics: false,
        'early-close': false,
        optimization: false,
        'paper-findings': false,
        'fixed-index-microstructure': false,
        'entry-confirmation': false,
        'index-regime-exits': false,
        'baseline-improvements': true,
      },
    },
  });

  const filtered = result.baselineImprovements.variants
    .find((item) => item.name === 'short-risk100bps');
  assert.equal(filtered.net.trades, 1);
  assert.ok(filtered.net.averageR > 0);
  assert.equal(filtered.costs.find((item) => item.costBps === 2).summary.trades, 1);
  assert.ok(filtered.positions.every((position) => (
    position.signal.side === 'short'
    && Math.abs(position.signal.price - position.signal.stop) / position.signal.price * 10_000 >= 100
  )));
  assert.equal(result.baseline.totalR, 0);
  assert.equal(positions.length, 2);
});

test('baseline tail-close research exits at the last completed bar before cutoff', () => {
  const dataset = {
    symbol: 'BE.US',
    day: '2026-12-21',
    bars: [
      { minute: 600, open: 100, high: 100.5, low: 99.5, close: 100, volume: 10 },
      { minute: 949, open: 100, high: 101, low: 99, close: 101, volume: 10 },
      { minute: 950, open: 101, high: 102, low: 100, close: 100.5, volume: 10 },
    ],
  };
  const result = shadowResearch({
    datasets: [dataset],
    baseline: {
      positions: [{
        day: '2026-12-21',
        reason: 'close',
        r: 0.5,
        signal: {
          symbol: 'BE.US',
          side: 'long',
          minute: 600,
          price: 100,
          stop: 98,
          target: 110,
          risk: 2,
        },
      }],
    },
    options: {
      shadowResearch: {
        parity: false, costs: false, 'reference-orb': false,
        statistics: false, 'early-close': false, optimization: false,
        'paper-findings': false, 'fixed-index-microstructure': false,
        'dynamic-exits': false, 'entry-confirmation': false,
        'index-regime-exits': false, 'baseline-improvements': false,
        'baseline-tail-close': true,
      },
    },
  });

  const at950 = result.baselineTailClose.variants
    .find((variant) => variant.closeMinute === 950);
  assert.equal(at950.positions[0].exitMinute, 950);
  assert.equal(at950.positions[0].exitPrice, 100.5);
  assert.equal(at950.positions[0].reason, 'early-close');
  assert.equal(result.baseline.totalR, 0);
});

test('baseline improvements keep eager risk bindings across a large batch', () => {
  const positions = Array.from({ length: 100 }, (_, index) => ({
    signal: {
      symbol: `SYM${index}.US`,
      side: index % 2 === 0 ? 'long' : 'short',
      price: 100,
      stop: index < 50 ? 99.9 : 98,
      minute: 600 + index,
    },
    reason: 'close',
    r: 0.1,
  }));
  const result = shadowResearch({
    datasets: [],
    baseline: { positions },
    options: {
      shadowResearch: {
        parity: false, costs: false, 'reference-orb': false,
        statistics: false, 'early-close': false, optimization: false,
        'paper-findings': false, 'fixed-index-microstructure': false,
        'entry-confirmation': false, 'index-regime-exits': false,
        'baseline-improvements': true,
      },
    },
  });
  const filtered = result.baselineImprovements.variants
    .find((item) => item.name === 'short-risk100bps');
  assert.equal(filtered.positions.length, 25);
  assert.ok(filtered.positions.every((position) => (
    Math.abs(position.signal.price - position.signal.stop) === 2
  )));
});

test('baseline improvements use the canonical signal risk', () => {
  const result = shadowResearch({
    datasets: [],
    baseline: {
      positions: [{
        signal: {
          symbol: 'AAPL.US', side: 'short', price: 100,
          stop: 100.1, risk: 1,
        },
        reason: 'close',
        r: 0.1,
      }],
    },
    options: {
      shadowResearch: {
        parity: false, costs: false, 'reference-orb': false,
        statistics: false, 'early-close': false, optimization: false,
        'paper-findings': false, 'fixed-index-microstructure': false,
        'entry-confirmation': false, 'index-regime-exits': false,
        'baseline-improvements': true,
      },
    },
  });
  const filtered = result.baselineImprovements.variants
    .find((item) => item.name === 'short-risk100bps');
  assert.equal(filtered.net.trades, 1);
  const strictRegime = result.baselineImprovements.variants
    .find((item) => item.name === 'short-risk100bps-regime-both');
  assert.equal(strictRegime.net.trades, 0);
});

test('index regime exit waits for activation and persistent SP500/XYZ100 disagreement', () => {
  const candidate = {
    symbol: 'AMD.US',
    day: '2026-12-10',
    bars: [
      { minute: 585, high: 101, low: 99, close: 100, volume: 100 },
      { minute: 586, high: 106, low: 101, close: 106, volume: 100 },
      { minute: 587, high: 107, low: 105, close: 107, volume: 100 },
      { minute: 588, high: 107, low: 105, close: 105, volume: 100 },
    ],
  };
  const indexBars = [
    { minute: 570, high: 100, low: 99, close: 99, volume: 1 },
    { minute: 571, high: 100, low: 99, close: 100, volume: 1 },
    { minute: 585, high: 102, low: 101, close: 102, volume: 1 },
    { minute: 586, high: 104, low: 103, close: 104, volume: 1 },
    { minute: 587, high: 103, low: 101, close: 101, volume: 1 },
    { minute: 588, high: 102, low: 100, close: 100, volume: 1 },
  ];
  const datasets = [
    candidate,
    { symbol: 'SP500.US', day: candidate.day, bars: indexBars },
    { symbol: 'XYZ100.US', day: candidate.day, bars: indexBars },
  ];
  const position = {
    day: candidate.day,
    reason: 'close',
    r: 0.7,
    signal: {
      symbol: candidate.symbol,
      side: 'long',
      minute: 585,
      price: 100,
      stop: 90,
      risk: 10,
    },
  };
  const result = shadowResearch({
    datasets,
    baseline: { positions: [position] },
    options: { shadowResearch: {
      parity: false, costs: false, 'reference-orb': false,
      statistics: false, 'early-close': false, optimization: false,
      'paper-findings': false, 'fixed-index-microstructure': false,
      'dynamic-exits': false, 'entry-confirmation': false,
      indexRegimeExits: true,
    } },
  });
  const variant = result.indexRegimeExits.variants
    .find((item) => item.name === 'both-persistence2-activate0.5R');
  assert.equal(variant.positions[0].reason, 'index-regime-flip');
  assert.equal(variant.positions[0].exitMinute, 588);
  assert.equal(variant.gross.trades, 1);
});

test('paper findings apply 14-day ATR, leverage cap, sizing and commission', () => {
  const datasets = Array.from({ length: 15 }, (_, index) => {
    const day = `2026-11-${String(index + 1).padStart(2, '0')}`;
    const current = session(day);
    current.bars = current.bars.map((bar) => ({
      ...bar,
      open: 100 + index,
      high: 104 + index,
      low: 96 + index,
      close: 101 + index,
    }));
    return current;
  });
  const result = shadowResearch({
    datasets,
    baseline: { positions: [] },
    options: {
      shadowResearch: {
        parity: false,
        costs: false,
        'reference-orb': false,
        statistics: false,
        'early-close': false,
        optimization: false,
        paperFindings: true,
      },
    },
  }).paperFindings;
  assert.equal(result.atrRuns.length, 8);
  assert.equal(result.atrRuns[0].summary.trades, 1);
  assert.equal(result.assumptions.positionRiskPct, 1);
  assert.equal(result.assumptions.maxLeverage, 4);
  assert.ok(Number.isFinite(result.atrRuns[0].portfolio.finalEquity));
  assert.deepEqual(result.acceptedRuns, []);
  assert.equal(result.atrRuns[0].portfolio.statisticallyEligible, false);
});

test('paper findings can run alone without triggering other modules', () => {
  const result = shadowResearch({
    datasets: [],
    baseline: { positions: [] },
    options: {
      shadowResearch: {
        parity: false,
        costs: false,
        'reference-orb': false,
        statistics: false,
        'early-close': false,
        optimization: false,
        'paper-findings': true,
      },
    },
  });
  assert.ok(result.paperFindings);
  assert.equal(result.parity, undefined);
  assert.equal(result.costs, undefined);
  assert.equal(result.referenceOrb, undefined);
  assert.equal(result.statistics, undefined);
  assert.equal(result.optimization, undefined);
  assert.equal(result.earlyClose, undefined);
});

test('fixed-index microstructure runs independently with point-in-time snapshots', () => {
  const dataset = session('2026-11-20');
  dataset.symbol = 'XYZ100.US';
  dataset.snapshots = [{
    capturedAt: '2026-11-20T09:45:00-05:00',
    oraclePx: 103,
    midPx: 103,
    spreadBps: 0.5,
    depthNotional: 1_000_000,
    microOffsetBps: 0.2,
  }];
  const position = {
    reason: 'target',
    r: 2,
    signal: {
      symbol: 'XYZ100.US',
      side: 'long',
      minute: 585,
      time: '2026-11-20T09:45:01-05:00',
      price: 103,
      stop: 100,
      risk: 3,
    },
  };
  const result = shadowResearch({
    datasets: [dataset],
    baseline: { positions: [position] },
    options: {
      shadowResearch: {
        parity: false,
        costs: false,
        'reference-orb': false,
        statistics: false,
        'early-close': false,
        optimization: false,
        'paper-findings': false,
        'fixed-index-microstructure': true,
      },
    },
  });
  assert.equal(result.paperFindings, undefined);
  assert.equal(result.fixedIndexMicrostructure.fifteenMinute.length, 32);
  assert.equal(
    result.fixedIndexMicrostructure.fifteenMinute
      .find((item) => item.name === 'combined-2R-0bps').summary.trades,
    1,
  );
  assert.equal(result.fixedIndexMicrostructure.livePaperReady, false);
});
