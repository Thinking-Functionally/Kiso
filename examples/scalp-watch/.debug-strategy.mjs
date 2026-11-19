import { add, assoc, clj_to_js, conj, count, divide, empty_p, eq, every_p, filter, first, get, gt, gte, hashMap, integer_p, js_to_clj, keyword, last, lt, lte, map, mapcat, max, merge, min, multiply, next, not, number_p, reduce, seq, str, subtract, take_last, truthy, vec, vector } from '@clojurewasm/kiso/runtime';

export let finite_number_p = function finite_number_p(n) {
  return (() => {
    let and__auto = number_p(n);
    return (truthy(and__auto)
      ? (() => {
        let and__auto__1 = eq(n, n);
        return (truthy(and__auto__1)
          ? (() => {
            let and__auto__2 = not(eq(n, Infinity));
            return (truthy(and__auto__2)
              ? not(eq(n, subtract(0, Infinity)))
              : and__auto__2);
          })()
          : and__auto__1);
      })()
      : and__auto);
  })();
};

export let mean = function mean(numbers) {
  return (() => {
    let n = count(numbers);
    return (truthy(eq(n, 0))
      ? 0
      : divide(reduce(add, 0, numbers), n));
  })();
};

export let bar_number = function bar_number(bar, field) {
  return get(bar, field, 0);
};

export let enrich_bars = function enrich_bars(bars) {
  return ((remaining) => ((cumulative_pv) => ((cumulative_volume) => ((recent) => ((output) => (() => {
    while (true) {
      const bar = first(remaining);
      if (truthy(bar)) {
        const high = bar_number(bar, keyword("high"));
        const low = bar_number(bar, keyword("low"));
        const close = bar_number(bar, keyword("close"));
        const volume = bar_number(bar, keyword("volume"));
        const typical = divide(add(high, low, close), 3);
        const next_pv = add(cumulative_pv, multiply(typical, volume));
        const next_volume = add(cumulative_volume, volume);
        const next_recent = vec(take_last(10, conj(recent, volume)));
        const remaining__tmp = next(remaining);
        const cumulative_pv__tmp = next_pv;
        const cumulative_volume__tmp = next_volume;
        const recent__tmp = next_recent;
        const output__tmp = conj(output, assoc(bar, keyword("vwap"), (truthy(gt(next_volume, 0))
          ? divide(next_pv, next_volume)
          : close), keyword("vol-ma10"), mean(next_recent)));
        remaining = remaining__tmp;
        cumulative_pv = cumulative_pv__tmp;
        cumulative_volume = cumulative_volume__tmp;
        recent = recent__tmp;
        output = output__tmp;
        continue;
      } else {
        return output;
      }
    }
  })())(vector()))(vector()))(0))(0))(bars);
};

export let opening_range = function opening_range(bars, options) {
  return (() => {
    let open_minute = get(options, keyword("market-open"), 540);
    let open_mins = get(options, keyword("open-mins"), 15);
    let window_end = add(open_minute, open_mins);
    let last_minute = (truthy(empty_p(bars))
      ? 0
      : get(last(bars), keyword("minute"), 0));
    let window = filter(function (bar) {
      return (() => {
        let minute = get(bar, keyword("minute"), 0);
        return (() => {
          let and__auto = gte(minute, open_minute);
          return (truthy(and__auto)
            ? lt(minute, window_end)
            : and__auto);
        })();
      })();
    }, bars);
    return (truthy((() => {
      let and__auto = seq(window);
      return (truthy(and__auto)
        ? gte(add(last_minute, 1), window_end)
        : and__auto);
    })())
      ? hashMap(keyword("orh"), reduce(max, map(function (_PCT_1) {
        return get(_PCT_1, keyword("high"), 0);
      }, window)), keyword("orl"), reduce(min, map(function (_PCT_1) {
        return get(_PCT_1, keyword("low"), 0);
      }, window)), keyword("window-end"), window_end)
      : null);
  })();
};

export let valid_bar_p = function valid_bar_p(bar) {
  return (() => {
    let high = get(bar, keyword("high"));
    let low = get(bar, keyword("low"));
    let close = get(bar, keyword("close"));
    let volume = get(bar, keyword("volume"));
    return (() => {
      let and__auto = finite_number_p(high);
      return (truthy(and__auto)
        ? (() => {
          let and__auto__3 = finite_number_p(low);
          return (truthy(and__auto__3)
            ? (() => {
              let and__auto__4 = finite_number_p(close);
              return (truthy(and__auto__4)
                ? (() => {
                  let and__auto__5 = finite_number_p(volume);
                  return (truthy(and__auto__5)
                    ? (() => {
                      let and__auto__6 = gte(high, low);
                      return (truthy(and__auto__6)
                        ? (() => {
                          let and__auto__8 = (() => {
                            let cmp__1__auto = low;
                            let cmp__2__auto = close;
                            let cmp__3__auto = high;
                            return (() => {
                              let and__auto__7 = lte(cmp__1__auto, cmp__2__auto);
                              return (truthy(and__auto__7)
                                ? lte(cmp__2__auto, cmp__3__auto)
                                : and__auto__7);
                            })();
                          })();
                          return (truthy(and__auto__8)
                            ? gte(volume, 0)
                            : and__auto__8);
                        })()
                        : and__auto__6);
                    })()
                    : and__auto__5);
                })()
                : and__auto__4);
            })()
            : and__auto__3);
        })()
        : and__auto);
    })();
  })();
};

export let signal_side = function signal_side(bar, rng, options) {
  return (() => {
    let price = get(bar, keyword("close"), 0);
    let vwap = get(bar, keyword("vwap"), price);
    let vol_ma = get(bar, keyword("vol-ma10"), 0);
    let volume = get(bar, keyword("volume"), 0);
    let factor = get(options, keyword("vol-factor"), 1.5);
    return (truthy((() => {
      let and__auto = gt(vol_ma, 0);
      return (truthy(and__auto)
        ? gte(volume, multiply(vol_ma, factor))
        : and__auto);
    })())
      ? (() => {
        if (truthy((() => {
          let and__auto = gt(price, keyword("orh")(rng));
          return (truthy(and__auto)
            ? gte(price, vwap)
            : and__auto);
        })())) return "long";
        if (truthy((() => {
          let and__auto = lt(price, keyword("orl")(rng));
          return (truthy(and__auto)
            ? lte(price, vwap)
            : and__auto);
        })())) return "short";
        if (truthy(keyword("else"))) return null;
        return null;
      })()
      : null);
  })();
};

export let make_signal = function make_signal(bar, rng, side, options) {
  return (() => {
    let price = get(bar, keyword("close"), 0);
    let midpoint = divide(add(keyword("orh")(rng), keyword("orl")(rng)), 2);
    let stop = (truthy(eq(get(options, keyword("stop-mode"), "range"), "mid"))
      ? midpoint
      : (truthy(eq(side, "long"))
        ? keyword("orl")(rng)
        : keyword("orh")(rng)));
    let risk = Math.abs(subtract(price, stop));
    return (truthy(gt(risk, 0))
      ? hashMap(keyword("symbol"), get(options, keyword("symbol"), ""), keyword("side"), side, keyword("time"), get(bar, keyword("time"), ""), keyword("minute"), get(bar, keyword("minute"), 0), keyword("price"), price, keyword("orh"), keyword("orh")(rng), keyword("orl"), keyword("orl")(rng), keyword("vwap"), get(bar, keyword("vwap"), price), keyword("vol-ratio"), divide(get(bar, keyword("volume"), 0), get(bar, keyword("vol-ma10"), 1)), keyword("stop"), stop, keyword("target"), (truthy(eq(side, "long"))
        ? add(price, multiply(get(options, keyword("target-r"), 2), risk))
        : subtract(price, multiply(get(options, keyword("target-r"), 2), risk))), keyword("risk"), risk)
      : null);
  })();
};

export let exit_result = function exit_result(signal, bar, reason) {
  return (() => {
    let direction = (truthy(eq(keyword("side")(signal), "long"))
      ? 1
      : -1);
    let price = get(bar, keyword("price"), keyword("price")(signal));
    return hashMap(keyword("time"), get(bar, keyword("time"), keyword("time")(signal)), keyword("price"), price, keyword("reason"), reason, keyword("r"), divide(multiply(subtract(price, keyword("price")(signal)), direction), keyword("risk")(signal)), keyword("pct"), multiply(divide(multiply(subtract(price, keyword("price")(signal)), direction), keyword("price")(signal)), 100));
  })();
};

export let simulate_exit = function simulate_exit(bars, signal) {
  return ((remaining) => (() => {
    while (true) {
      const bar = first(remaining);
      if (truthy(bar)) {
        const high = get(bar, keyword("high"), 0);
        const low = get(bar, keyword("low"), 0);
        const long_p = eq(keyword("side")(signal), "long");
        const stopped_p = (truthy(long_p)
          ? lte(low, keyword("stop")(signal))
          : gte(high, keyword("stop")(signal)));
        const targeted_p = (truthy(long_p)
          ? gte(high, keyword("target")(signal))
          : lte(low, keyword("target")(signal)));
        if (truthy(stopped_p)) {
          return exit_result(signal, hashMap(keyword("time"), keyword("time")(bar), keyword("price"), keyword("stop")(signal)), "stop");
        } else {
          if (truthy(targeted_p)) {
            return exit_result(signal, hashMap(keyword("time"), keyword("time")(bar), keyword("price"), keyword("target")(signal)), "target");
          } else {
            const remaining__tmp = next(remaining);
            remaining = remaining__tmp;
            continue;
          }
        }
      } else {
        const final_bar = last(bars);
        return exit_result(signal, (truthy(final_bar)
          ? hashMap(keyword("time"), keyword("time")(final_bar), keyword("price"), keyword("close")(final_bar))
          : hashMap(keyword("time"), keyword("time")(signal), keyword("price"), keyword("price")(signal))), "close");
      }
    }
  })())(filter(function (bar) {
    return gt(get(bar, keyword("minute"), 0), keyword("minute")(signal));
  }, bars));
};

export let scan = function scan(bars, options) {
  return (truthy((() => {
    let and__auto = every_p(valid_bar_p, bars);
    return (truthy(and__auto)
      ? seq(bars)
      : and__auto);
  })())
    ? (() => {
      let enriched = enrich_bars(bars);
      let rng = opening_range(enriched, options);
      return (truthy(rng)
        ? ((remaining) => ((seen) => ((output) => (() => {
          while (true) {
            const bar = first(remaining);
            if (truthy(bar)) {
              const side = signal_side(bar, rng, options);
              const duplicate_p = (() => {
                let and__auto = side;
                return (truthy(and__auto)
                  ? (() => {
                    let and__auto__9 = get(seen, side);
                    return (truthy(and__auto__9)
                      ? not(get(options, keyword("every-bar"), false))
                      : and__auto__9);
                  })()
                  : and__auto);
              })();
              if (truthy((() => {
                let and__auto = side;
                return (truthy(and__auto)
                  ? not(duplicate_p)
                  : and__auto);
              })())) {
                const signal = make_signal(bar, rng, side, options);
                const remaining__tmp = next(remaining);
                const seen__tmp = assoc(seen, side, true);
                const output__tmp = (truthy(signal)
                  ? conj(output, signal)
                  : output);
                remaining = remaining__tmp;
                seen = seen__tmp;
                output = output__tmp;
                continue;
              } else {
                const remaining__tmp = next(remaining);
                const seen__tmp = seen;
                const output__tmp = output;
                remaining = remaining__tmp;
                seen = seen__tmp;
                output = output__tmp;
                continue;
              }
            } else {
              return hashMap(keyword("range"), rng, keyword("bars"), enriched, keyword("signals"), output);
            }
          }
        })())(vector()))(hashMap()))(filter(function (_PCT_1) {
          return gte(keyword("minute")(_PCT_1), keyword("window-end")(rng));
        }, enriched))
        : hashMap(keyword("range"), null, keyword("bars"), enriched, keyword("signals"), vector()));
    })()
    : hashMap(keyword("range"), null, keyword("bars"), vector(), keyword("signals"), vector(), keyword("error"), "invalid-bar-data"));
};

export let analyze = function analyze(input) {
  return (() => {
    let bars = vec(get(input, keyword("bars"), vector()));
    let raw_options = get(input, keyword("options"), hashMap());
    let symbol = get(raw_options, keyword("symbol"), get(input, keyword("symbol"), ""));
    let market_open = (truthy(str(symbol).endsWith(".US"))
      ? 570
      : 540);
    let options = merge(hashMap(keyword("market-open"), market_open, keyword("open-mins"), 15, keyword("vol-factor"), 1.5, keyword("stop-mode"), "range", keyword("target-r"), 2, keyword("every-bar"), false), raw_options);
    let result = scan(bars, options);
    return (truthy(keyword("error")(result))
      ? hashMap(keyword("ok"), false, keyword("error"), keyword("error")(result))
      : (() => {
        let signals = keyword("signals")(result);
        let exits = map(function (signal) {
          return assoc(simulate_exit(keyword("bars")(result), signal), keyword("signal"), signal);
        }, signals);
        let latest = last(keyword("bars")(result));
        return hashMap(keyword("ok"), true, keyword("symbol"), symbol, keyword("range"), keyword("range")(result), keyword("latest"), latest, keyword("signals"), signals, keyword("positions"), vec(exits));
      })());
  })();
};

export let backtest = function backtest(input) {
  return (() => {
    let days = get(input, keyword("days"), vector());
    let options = get(input, keyword("options"), hashMap());
    let results = map(function (day) {
      return analyze(hashMap(keyword("bars"), get(day, keyword("bars"), vector()), keyword("options"), assoc(options, keyword("symbol"), get(day, keyword("symbol"), ""))));
    }, days);
    let positions = vec(mapcat(keyword("positions"), results));
    let wins = filter(function (_PCT_1) {
      return gt(keyword("r")(_PCT_1), 0);
    }, positions);
    let total_r = reduce(add, 0, map(keyword("r"), positions));
    let average_pct = (truthy(empty_p(positions))
      ? 0
      : divide(reduce(add, 0, map(keyword("pct"), positions)), count(positions)));
    return hashMap(keyword("ok"), true, keyword("days"), count(days), keyword("signals"), count(positions), keyword("wins"), count(wins), keyword("win-rate"), (truthy(empty_p(positions))
      ? 0
      : multiply(100, divide(count(wins), count(positions)))), keyword("total-r"), total_r, keyword("average-r"), (truthy(empty_p(positions))
      ? 0
      : divide(total_r, count(positions))), keyword("average-pct"), average_pct, keyword("targets"), count(filter(function (_PCT_1) {
      return eq(keyword("reason")(_PCT_1), "target");
    }, positions)), keyword("stops"), count(filter(function (_PCT_1) {
      return eq(keyword("reason")(_PCT_1), "stop");
    }, positions)), keyword("closes"), count(filter(function (_PCT_1) {
      return eq(keyword("reason")(_PCT_1), "close");
    }, positions)), keyword("positions"), positions);
  })();
};

export let validate_options_json = function validate_options_json(text) {
  return (() => {
    let options = js_to_clj(JSON.parse(text), keyword("keywordize-keys"), true);
    let open_mins = get(options, keyword("open-mins"), 15);
    let factor = get(options, keyword("vol-factor"), 1.5);
    let target_r = get(options, keyword("target-r"), 2);
    return hashMap(keyword("ok"), (() => {
      let and__auto = integer_p(open_mins);
      return (truthy(and__auto)
        ? (() => {
          let and__auto__10 = gte(open_mins, 1);
          return (truthy(and__auto__10)
            ? (() => {
              let and__auto__11 = lte(open_mins, 60);
              return (truthy(and__auto__11)
                ? (() => {
                  let and__auto__12 = finite_number_p(factor);
                  return (truthy(and__auto__12)
                    ? (() => {
                      let and__auto__13 = gte(factor, 0.1);
                      return (truthy(and__auto__13)
                        ? (() => {
                          let and__auto__14 = lte(factor, 20);
                          return (truthy(and__auto__14)
                            ? (() => {
                              let and__auto__15 = finite_number_p(target_r);
                              return (truthy(and__auto__15)
                                ? (() => {
                                  let and__auto__16 = gte(target_r, 0.1);
                                  return (truthy(and__auto__16)
                                    ? lte(target_r, 20)
                                    : and__auto__16);
                                })()
                                : and__auto__15);
                            })()
                            : and__auto__14);
                        })()
                        : and__auto__13);
                    })()
                    : and__auto__12);
                })()
                : and__auto__11);
            })()
            : and__auto__10);
        })()
        : and__auto);
    })());
  })();
};

export let analyze_json = function analyze_json(text) {
  return JSON.stringify(clj_to_js(analyze(js_to_clj(JSON.parse(text), keyword("keywordize-keys"), true))));
};

export let backtest_json = function backtest_json(text) {
  return JSON.stringify(clj_to_js(backtest(js_to_clj(JSON.parse(text), keyword("keywordize-keys"), true))));
};