import assert from 'node:assert/strict';
import { mkdtemp, readFile, rm, writeFile } from 'node:fs/promises';
import { join } from 'node:path';
import { after, test } from 'node:test';
import { fileURLToPath, pathToFileURL } from 'node:url';
import { compile } from '@clojurewasm/kiso/compiler';

async function loadShadowResearch() {
  const directory = await mkdtemp(fileURLToPath(new URL('../.shadow-research-test-', import.meta.url)));
  const source = await readFile(new URL('../src/shadow_research.cljs', import.meta.url), 'utf8');
  await writeFile(
    join(directory, 'shadow-research.mjs'),
    compile(source, { filename: 'scalp-watch/shadow_research.cljs' }).code,
  );
  return {
    module: await import(`${pathToFileURL(join(directory, 'shadow-research.mjs')).href}?${Date.now()}`),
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
