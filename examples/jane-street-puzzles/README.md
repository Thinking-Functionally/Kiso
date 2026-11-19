# Jane Street Puzzles — ClojureScript / Kiso

以 ClojureScript 重現參考程式嘅數學、算法及資料處理，並以繁體廣東話解釋交易應用。

已逐檔移植 **78 個非空題目及 README 工具**；兩個空白佔位檔保留原狀。
全量執行驗收 **78/78 通過**：59 個 `solved`、5 個 `approximate`、14 個 `given-solution`。
下表只表示檔案覆蓋；實際執行、逾時及錯誤見
[validation.json](docs/validation.json)。`given-solution` 表示參考程式已提供人工解答，
程式只重現後續計算，唔代表自動解出原題。

## 執行

所有命令喺呢個目錄內執行；唔需要更改 repository root。

```sh
npm install --workspaces=false --cache .npm-cache
npm run build
npm run list
npm run solve -- 2024-08
npm run solve -- 2024-03 --timeout-ms 150000
npm run solve -- trading
npm run solve -- all --timeout-ms 600000
npm test
npm run tutorial
npm run figures
npm run audit
# 重新產生全部證據並驗收：
npm run verify
```

Miniflare／Wasm Component deployment sample：

```sh
npm run deploy:build
npm run deploy:test
```

全部題目可用 bounded parallel worker process：

```sh
npm run solve -- all-parallel --concurrency 8 --heavy-concurrency 1 --timeout-ms 600000
```

預設及 CLI 硬上限都是 8；預設分配 1 個 heavy lane + 7 個 light lane。
曾測試 2 heavy，Number Cross 5 會觸發 Z3 Emscripten 2GB memory-growth
limit，所以重 solver 必須保持 process isolation 加串行。
native Z3 crash 會由 fresh worker thread retry，普通 timeout/unknown 唔會
偽裝成成功。完成順序可能不同，但 `validation.json`
仍按 inventory/source order 排序；每題都使用獨立 `worker_threads` Node/Z3
worker，而唔係 child-process Promise pool。每個 thread 有獨立 V8 state、
timeout、terminate 同 native-crash retry。

完整 build、WIT component、Cloudflare workerd/Miniflare、input limit 及帳戶/IP
安全邊界見 [deploy/README.md](deploy/README.md)。呢個部署目前只包含真正 AS
Wasm 核心同 connectivity worker；Hooks 10 嘅 Z3 長任務仍需獨立 solver service，
唔會用 fixture 冒充完成。

完整教學：[TUTORIALS.md](TUTORIALS.md)。

- Node 及本地 `../../packages/kiso` 已編譯版本係執行前提；呢個 example 唔會修改或編譯其他目錄。
- `src/puzzles` 只接受 `.cljs`：算法、Z3 封裝、BigInt interop 同 README 表格工具都係 ClojureScript。
- Z3 透過 ClojureScript `js/import` 載入 npm WASM 套件。
- Almost Magic 使用本機 OR-Tools CP-SAT WASM，保留原程式嘅整數最佳化模型；明確使用 `executor: 'direct'`，唔會將模型送去雲端服務。
- `scripts/*.mjs` 只負責 Node 編譯、檔案 I/O、程序隔離及驗收；唔包含題目求解算法。
- CLI 使用獨立子程序執行每題。逾時、無解及錯誤有不同狀態，並回傳非零 exit code。
- 部分約束題（例如 Block Party 2、Hooks 8、Hooks 10）需要較長搜尋時間；全量驗收用 `--timeout-ms 600000`，唔好將預設 35 秒逾時解讀成無解。
- JavaScript Number 只適合安全整數及近似浮點運算；精確計數使用 BigInt，JSON 以十進制字串輸出。
- 數值駐點、局部最優同可行解，都唔自動等於全域最優證明。
- `npm test` 逐個測試檔執行，避免多個 WASM 求解器爭用資源而造成假逾時。
- 預設測試包括全部無提示完整搜尋，唔需要 opt-in 環境變數；目前 121 個測試全部通過，0 失敗、0 跳過。
- `npm run update-readme` 用 ClojureScript 更新月份表格。
- `npm run reference-data` 只從凍結來源轉錄人工辨認題嘅固定輸入至 `data/reference-inputs.json`；唔執行 Python，亦唔會重設 reference 雜湊基準。

## 覆蓋

`npm run inventory` 產生逐檔對照清單；`npm run audit` 會喺缺少移植或驗證證據時失敗，
唔會將檔案存在當成解答正確。
全部 93 個 reference 檔（包括字典）由 [reference-manifest.json](docs/reference-manifest.json) 保護；
重新產生 inventory 唔會掩蓋 reference 改動。執行證據亦綁定算法、資料、Node 腳本及 dependency lockfile 嘅摘要。

<!-- TABLE_START -->
|      |  1 |  2 |  3 |  4 |  5 |  6 |  7 |  8 |  9 | 10 | 11 | 12 |
|------|----|----|----|----|----|----|----|----|----|----|----|----|
| 2014 | [cljs](src/puzzles/y2014m01.cljs) | [cljs](src/puzzles/y2014m02.cljs) |  |  |  |  |  |  |  |  |  |  |
| 2015 |  |  |  |  |  |  |  | [cljs](src/puzzles/y2015m08.cljs) |  |  |  |  |
| 2016 |  |  | [cljs](src/puzzles/y2016m03.cljs) |  | [cljs](src/puzzles/y2016m05.cljs) |  |  |  |  |  |  |  |
| 2017 |  |  |  | [cljs](src/puzzles/y2017m04.cljs) |  |  |  |  |  |  | [cljs](src/puzzles/y2017m11.cljs) |  |
| 2018 |  | [cljs](src/puzzles/y2018m02.cljs) |  |  |  | [cljs](src/puzzles/y2018m06.cljs) |  | [cljs](src/puzzles/y2018m08.cljs) |  |  |  | [cljs](src/puzzles/y2018m12.cljs) |
| 2019 |  |  | [cljs](src/puzzles/y2019m03.cljs) | [cljs](src/puzzles/y2019m04.cljs) |  | [cljs](src/puzzles/y2019m06.cljs) |  | [cljs](src/puzzles/y2019m08.cljs) | [cljs](src/puzzles/y2019m09.cljs) |  | [cljs](src/puzzles/y2019m11.cljs) |  |
| 2020 |  | [cljs](src/puzzles/y2020m02.cljs) | empty |  |  | [cljs](src/puzzles/y2020m06.cljs) |  | [cljs](src/puzzles/y2020m08.cljs) |  | [cljs](src/puzzles/y2020m10.cljs) | empty | [cljs](src/puzzles/y2020m12.cljs) |
| 2021 | [cljs](src/puzzles/y2021m01.cljs) | [cljs](src/puzzles/y2021m02.cljs) |  | [cljs](src/puzzles/y2021m04.cljs) | [cljs](src/puzzles/y2021m05.cljs) |  |  | [cljs](src/puzzles/y2021m08.cljs) | [cljs](src/puzzles/y2021m09.cljs) | [cljs](src/puzzles/y2021m10.cljs) |  | [cljs](src/puzzles/y2021m12.cljs) |
| 2022 | [cljs](src/puzzles/y2022m01.cljs) | [cljs](src/puzzles/y2022m02.cljs) | [cljs](src/puzzles/y2022m03.cljs) | [cljs](src/puzzles/y2022m04.cljs) | [cljs](src/puzzles/y2022m05.cljs) | [cljs](src/puzzles/y2022m06.cljs) | [cljs](src/puzzles/y2022m07.cljs) | [cljs](src/puzzles/y2022m08.cljs) | [cljs](src/puzzles/y2022m09.cljs) | [cljs](src/puzzles/y2022m10.cljs) | [cljs](src/puzzles/y2022m11.cljs) | [cljs](src/puzzles/y2022m12.cljs) |
| 2023 | [cljs](src/puzzles/y2023m01.cljs) | [cljs](src/puzzles/y2023m02.cljs) | [cljs](src/puzzles/y2023m03.cljs) | [cljs](src/puzzles/y2023m04.cljs) | [cljs](src/puzzles/y2023m05.cljs) | [cljs](src/puzzles/y2023m06.cljs) | [cljs](src/puzzles/y2023m07.cljs) | [cljs](src/puzzles/y2023m08.cljs) | [cljs](src/puzzles/y2023m09.cljs) | [cljs](src/puzzles/y2023m10.cljs) | [cljs](src/puzzles/y2023m11.cljs) | [cljs](src/puzzles/y2023m12.cljs) |
| 2024 | [cljs](src/puzzles/y2024m01.cljs) | [cljs](src/puzzles/y2024m02.cljs) | [cljs](src/puzzles/y2024m03.cljs) | [cljs](src/puzzles/y2024m04.cljs) | [cljs](src/puzzles/y2024m05.cljs) | [cljs](src/puzzles/y2024m06.cljs) | [cljs](src/puzzles/y2024m07.cljs) | [cljs](src/puzzles/y2024m08.cljs) | [cljs](src/puzzles/y2024m09.cljs) | [cljs](src/puzzles/y2024m10.cljs) | [cljs](src/puzzles/y2024m11.cljs) | [cljs](src/puzzles/y2024m12.cljs) |
| 2025 | [cljs](src/puzzles/y2025m01.cljs) | [cljs](src/puzzles/y2025m02.cljs) | [cljs](src/puzzles/y2025m03.cljs) | [cljs](src/puzzles/y2025m04.cljs) | [cljs](src/puzzles/y2025m05.cljs) | [cljs](src/puzzles/y2025m06.cljs) | [cljs](src/puzzles/y2025m07.cljs) | [cljs](src/puzzles/y2025m08.cljs) | [cljs](src/puzzles/y2025m09.cljs) | [cljs](src/puzzles/y2025m10.cljs) | [cljs](src/puzzles/y2025m11.cljs) | [cljs](src/puzzles/y2025m12.cljs) |

<!-- TABLE_END -->

## 來源及授權

Python 參考：[Miguel Barbosa Pereira / jane-street-puzzles](https://github.com/miguelbper/jane-street-puzzles)，
Copyright (c) 2025 Miguel Barbosa Pereira，MIT；完整條款見 [LICENSE](LICENSE)。
原始資料保留喺 [docs/reference/jane-street-puzzles](docs/reference/jane-street-puzzles)，不作執行後端。

交易部分只係教育模型，唔代表 Jane Street 內部策略，亦唔構成投資建議或盈利保證。
