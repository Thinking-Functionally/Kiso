# @thinking-functionally/stats

R-like statistical computing and graphics in ClojureScript, compiled by Kiso.
This covers CSV, `summary`, `lm`, a scatter plot and distributions.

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
| `lag`, `lead`, `difference` | NA-preserving ordered series transforms |
| `autocovariance`, `acf`, `rolling-mean`, `rolling-sd` | Shared dense/pairwise time-series primitives |
| `panel-order`, `panel-groups`, `balanced-panel?` | Entity/time panel indexing checks |
| `within`, `first-difference` | Fixed-effect and dynamic panel transformations |
| `parse-formula`, `model-matrix` | R-like additive formulas and the reusable design matrix |
| `least-squares`, `weighted-least-squares` | Householder QR numerical core for model modules |
| `lm`, `confint` | Ordinary or weighted least squares and confidence intervals |
| `coef`, `vcov`, `predict`, `fitted`, `residuals` | R-like fitted-model interface |
| `scatter`, `add-fit`, `render-svg` | Plot described as data, rendered to SVG |

Formulas are strings (`"y ~ x1 + x2"`, `"y ~ 0 + x"`) or maps
(`{:response :y :terms [:x1 :x2] :intercept true}`). Interactions and
transformations are not supported. `~` cannot be used in a quoted form
because the Clojure reader reads it as unquote.

Weighted least squares uses a numeric column named by `:weights`. Rows with
NA in the weight column are omitted as they are for formula variables; zero
weights remain in the fitted/residual arrays but do not contribute to fitting
or residual degrees of freedom.

```clojure
(s/lm data "y ~ x + group" {:weights :w})

;; Reusable by models in separate modules:
(s/model-matrix data "y ~ x + group" {:weights :w})
```

Time-series operations are domain-neutral: finance and econometrics layers can
reuse the same ordering and NA semantics.

```clojure
(s/lag observations 2)
(s/difference observations)
(s/acf observations 12)
(s/rolling-mean observations 20)
```

Panel operations return vectors in original row order unless the function is
explicitly asking for sorted groups:

```clojure
(s/panel-order data :entity :time)
(s/within data :value :entity)
(s/first-difference data :value :entity :time)
```

`acf` uses R's biased dense normalization (`1/n`). For missing pairs, the
numerator is pairwise-complete and the denominator remains the number of
non-missing observations.

Fitted models retain their design plan, so `predict` can encode new numeric
and factor data exactly as in the original fit:

```clojure
(s/coef model)
(s/vcov model)                  ; {:terms [...] :matrix [...]}
(s/predict model new-data)
(s/fitted model)
(s/residuals model)
```

Rows with a missing predictor return `nil` from `predict`; unseen factor
levels are errors rather than silently acquiring a new dummy column.

## Distributions

```clojure
(def d (s/gamma {:shape 2 :rate 0.5}))
(s/pdf d 1.5)
(s/quantile d 0.975)
(s/sample d (s/rng 42) 100)   ; reproducible
```

| Constructor | R equivalent |
|---|---|
| `(normal mean sd)` | `norm` |
| `(uniform min max)` | `unif` |
| `(exponential rate)` | `exp` |
| `(gamma {:shape s :rate r})` or `:scale` | `gamma` |
| `(chi-squared df)` | `chisq` |
| `(beta a b)` | `beta` |
| `(student-t df)` | `t` |
| `(f-dist df1 df2)` | `f` |
| `(binomial n prob)` | `binom` |
| `(poisson lambda)` | `pois` |

Each supports `pdf`, `log-pdf`, `cdf`, `quantile`, `support`, `mean`,
`variance` and `sample`.

## Semantics compared with R

The rule is to match R's results unless a difference is listed here. Incanter
informs the shape of the API, but compatibility with it is not a goal.

- Invalid distribution parameters raise an error; R returns `NaN` with a warning.
- Sampling takes a generator instead of using `set.seed`. It inverts the cdf, so
  the numbers differ from R's `r*` functions and large samples are not fast.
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

To use the library from another Vite project, install it and use the
`@thinking-functionally/kiso/vite` plugin. The package declares its Clojure
namespace roots through this `package.json` metadata:

```json
{
  "kiso": {
    "namespaces": ["stats"],
    "sourceRoot": "src"
  }
}
```

Kiso resolves emitted `stats/...js` imports from declared dependencies. No
per-namespace Vite alias is required.
