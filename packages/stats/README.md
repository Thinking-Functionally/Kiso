# @thinking-functionally/stats

R-like statistical computing and graphics in ClojureScript, compiled by Kiso.
This is a first slice: CSV, `summary`, `lm` and a scatter plot.

```clojure
(ns my.analysis
  (:require [stats.core :as s]))

(def cars (s/read-csv "weight,mpg\n2.62,21\n3.57,14.3\n2.2,32.4\nNA,17.8"))

(s/summary cars)

(def model (s/lm cars "mpg ~ weight"))
(:coefficients model)          ; [{:term :estimate :std-error :t :p} ...]
(s/confint model)

(-> (s/scatter cars :weight :mpg)
    (s/add-fit model)
    (s/render-svg))            ; SVG string
```

## API

| Function | Purpose |
|---|---|
| `dataset`, `read-csv` | Build a dataset from `[name values]` pairs or CSV text |
| `column`, `nrow`, `ncol` | Access a dataset |
| `summary` | Quartiles and mean for numeric columns, counts for others |
| `lm`, `confint` | Ordinary least squares and confidence intervals |
| `scatter`, `add-fit`, `render-svg` | Plot described as data, rendered to SVG |

Formulas are strings (`"y ~ x1 + x2"`, `"y ~ 0 + x"`) or maps
(`{:response :y :terms [:x1 :x2] :intercept true}`). Interactions and
transformations are not supported. `~` cannot be used in a quoted form
because the Clojure reader reads it as unquote.

## Semantics compared with R

- `nil` is NA and is distinct from `NaN`. `lm` omits NA rows and raises an error
  for `NaN` or infinite values. `summary` propagates `NaN`.
- `read-csv` reads empty cells and `NA` as NA, in text columns too.
- Text columns are treatment-coded with the first level, in code-unit order, as
  the reference.
- Aliased coefficients are `NaN` (R prints `NA`).
- A CSV header is used whole as the column name, so `km/h` is `:km/h`. Labels
  and term names show the full name, including any namespace.

## Development

From this directory, with `packages/kiso` built:

```bash
npm test         # unit tests; expected values come from R
npm run demo     # Vite demo with HMR
npm run build    # compile the library to dist/
```

To use the library from another Vite project, add an alias from
`stats/core.js` to `src/stats/core.cljs`, as in `demo/vite.config.js`.
