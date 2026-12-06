# NEXT AI HANDOVER — Aura / T1000

## Current state — 2026-12-06

This is the live section; everything below it is the 2026-11-22 Issue #21 session and is kept as
history (its branch and SHA notes are stale).

- **Branch:** `feature/desktop-app`. **HEAD:** `1da2f14` before this session's commits;
  `origin/feature/desktop-app` is verified and was at that same commit, so history and remote are
  no longer the blocker earlier entries describe.
- **This session's commits (pushed to `origin/feature/desktop-app`):** `ba12cab` — the two
  repository tests and their harness; `9d816e4` — the handover hash. A follow-up docs commit records
  these hashes here.
- **Working tree:** carries substantial unrelated uncommitted work (95 files) that this session did
  not touch. It was preserved; only this capability's test file and the documents were staged.
- **Last capability shipped:** evidence-aware inspection reuse — a retry skips the read-only
  inspection when the pinned commit is unchanged and its recorded evidence is complete, young enough
  and still describes the live default branch head; otherwise it inspects again for a recorded reason.
  Full reuse (`CheckBase`), four-reads-only reuse for a run that stopped before pinning
  (`CheckBaseReadsOnly`), and the evidence columns on `self_development_runs` (schema 11 → 12) all
  landed in `0e23ff1`, `60ebd2f` and `1da2f14`.
- **This session:** closed the two remaining untested branches with two real-Room repository tests
  (pinned run with a moved base; an inspection whose file read failed) and split the scripted base
  head from the review branch so those cases are expressible. `com.aura.ai.autonomy.*` →
  **16 suites, 138 tests, 0 failures, 0 skipped**. No production code changed.
- **Next milestone:** implement slice **W1** of `docs/AURA_SELF_DEV_WRITE_CAPABILITY.md` —
  `SelfDevelopmentWritePolicy` (branch shape, path allow/deny lists, size caps, expected-base hash,
  diff-budget rules) with its unit tests and no I/O. W2 (intent storage + apply/diff) follows. Merge,
  deploy, APK install and repository creation remain owner actions.

Session: 2026-11-22 (second session). Directive: GitHub issue `ferreiraeshawn8209-app/aura-ai#21`.

## Current branch

`directive/issue-21-canonical-mission` — local only. It points at the same commit as
`codex/aura-original`, so **none of the Issue #21 work is committed**; it lives in the working tree.

## Latest commit SHA

`471ef9d` — "Record Builder generation cap verification", unchanged. Nothing was committed or pushed
(see **Blockers**).

## Files changed this session

Added (main):

- `android/app/src/main/java/com/aura/ai/trading/backtest/BacktestModels.kt`
- `android/app/src/main/java/com/aura/ai/trading/backtest/BacktestEngine.kt`
- `android/app/src/main/java/com/aura/ai/trading/backtest/OverfittingScreener.kt`
- `android/app/src/main/java/com/aura/ai/trading/backtest/BacktestReport.kt`
- `android/app/src/main/java/com/aura/ai/trading/backtest/TradingBacktestService.kt`
- `android/app/src/main/java/com/aura/ai/trading/data/repository/BinanceHistoricalPriceRepository.kt`

Added (test):

- `android/app/src/test/java/com/aura/ai/trading/backtest/BacktestEngineTest.kt`
- `android/app/src/test/java/com/aura/ai/trading/backtest/OverfittingScreenerTest.kt`
- `android/app/src/test/java/com/aura/ai/trading/backtest/TradingBacktestServiceTest.kt`
- `android/app/src/test/java/com/aura/ai/trading/data/repository/BinanceHistoricalPriceRepositoryTest.kt`

Modified (main):

- `android/app/src/main/java/com/aura/ai/trading/data/repository/BinanceDemoTradingRepository.kt`
  — `normalizeSymbol` delegates to the shared `BinanceSymbolPolicy`; the file-level
  `Call.executeCancellable()` is now `internal` so the historical repository reuses it.
- `android/app/src/main/java/com/aura/ai/ui/trading/TradingViewModel.kt` — injects the backtest
  service; `runBacktest()` plus interval/running/message/report state.
- `android/app/src/main/java/com/aura/ai/ui/trading/TradingScreen.kt` — "Backtest · simulated only"
  card with the disclaimer, interval selector, run button and rendered report.

Docs: `docs/ISSUE_21_AUDIT_AND_PLAN.md`, `AI_HANDOVER.md`, `PROJECT_STATUS.md`, `NEXT_AI_HANDOVER.md`.

## Features implemented

**Backtest engine (demo-only, no live trading).**

- validated OHLCV bar series; a bar whose high/low do not cover its open/close is rejected;
- a decision taken from completed bars up to *i* is filled at bar *i+1*'s **open** (no look-ahead);
- fees on each notional plus half the quoted spread and all slippage against the trader on both sides;
- realised results (an open position is closed at the final close) and an equity curve that starts at
  the starting capital;
- metrics: total return, max drawdown, win rate, profit factor, average trade;
- a buy-and-hold benchmark over the same bars with the same costs;
- an overfitting screen: trade-count minimums, first-half/second-half split, single-trade
  concentration, and failure to beat the benchmark;
- a report whose first line states the result is simulated — not earnings, not a live trading record,
  not a prediction.

**Historical market data.**

- credential-free `GET https://data-api.binance.vision/api/v3/klines` (15m/1h/4h/1d, 4–1000 bars),
  15 s call timeout, cancellation-aware, `Result`-returning;
- no API key read, stored or sent; the class cannot place an order;
- fail-closed validation: out-of-order candles, incomplete rows, invalid prices, bad symbol, empty
  series and out-of-range limits all fail with a specific message instead of a partial series;
- `TradingBacktestService` is the single seam from symbol → `BacktestResult`, with a public
  `summarize(symbol, interval)` returning a `BacktestSummary`; the engine types stay `internal`.
- The Trading screen has a backtest card: 15m/1h/4h/1d selector, "Run backtest on <SYMBOL>" button,
  the simulation disclaimer above the numbers, and the full report below it.

## Build results

`./gradlew :app:compileDebugKotlin` → **BUILD SUCCESSFUL in 29s**, `EXIT=0` after the UI wiring
(log `backups/issue21-phase7c-ui-compile.log`). `compileDebugUnitTestKotlin` and Hilt processing
succeeded inside the test run below.

**Debug APK built (2026-11-21):** `./gradlew :app:assembleDebug --offline --max-workers=1 --console=plain`
→ **BUILD SUCCESSFUL in 4m 56s**, `EXIT=0` (log `backups/assemble-debug.log`).
Artifact `android/app/build/outputs/apk/debug/app-debug.apk`, 105,912,794 bytes,
**SHA-256 `c1ded21a5692655e28ac20734be296dfb23d6bdde81a4b41b901427013a8c2f1`**,
applicationId `com.aura.ai.debug`, versionCode 1 / versionName 1.0.0.
`apksigner verify --print-certs` passes with the `auraLocalDebug` key (cert SHA-256
`59df53c4…7da3a3b`).

**Installed and accepted on device (same day):** owner approved `c1ded21a…013a8c2f1`, the file was
re-hashed (exact match) and `adb install -r` returned `Success`; `firstInstallTime` stayed
2026-10-30 01:25:43, so app data survived. A real BTCUSDT/1h backtest rendered on the Honor:
500 bars, 9 closed trades, total return -14.82% vs buy-and-hold -22.99%, robustness
`INSUFFICIENT_EVIDENCE` with the card's own 12-trade warning. Dump:
`android/app/build/acceptance/ui-backtest-2026-11-21.xml`.

The first UI compile failed with `'public' function exposes its 'internal' parameter type
'TradingBacktestService'` at `TradingViewModel.kt:60`. It was fixed with a narrow public facade
(`BacktestSummary` + `summarize`) rather than by making the engine or its models public.

## Tests executed and results

```
./gradlew :app:testDebugUnitTest --tests "com.aura.ai.trading.*" --offline --max-workers=1
```

**PASS** — `BUILD SUCCESSFUL in 1m 2s`, `EXIT=0`, fresh JUnit XML: **11 suites / 49 tests / 0 failures
/ 0 errors / 0 skipped**. New this session: `BinanceHistoricalPriceRepositoryTest` 7/7,
`TradingBacktestServiceTest` 4/4; the 38 earlier trading tests are unchanged. Log:
`backups/issue21-phase7b-kline-tests.log`.

Failures met and fixed during the session:

1. `Unresolved reference 'DEFAULT_LIMIT'` — the default parameter pointed at the repository's own
   companion instead of `BinanceKlinesPolicy`.
2. All 11 new tests failed with "Method put in org.json.JSONArray not mocked" — the parser used
   `org.json`, an Android stub with no JVM implementation. The parser was rewritten on
   kotlinx.serialization, which also made its malformed-payload paths testable.

## What was actually verified

- The request is a credential-free GET to `data-api.binance.vision/api/v3/klines` with the right
  symbol, interval and limit, carrying no `X-MBX-APIKEY` or `Authorization` header.
- Parsing of the documented 12-field payload shape into OHLCV bars, in exchange order.
- Every fail-closed path listed above, including that no HTTP request is sent for an invalid symbol
  or an out-of-range limit.
- End-to-end: candles arriving over HTTP reach `BacktestEngine` and produce a rendered simulation;
  a short series yields `INSUFFICIENT_EVIDENCE` rather than a fabricated result.
- **Live check:** the real endpoint returned HTTP 200 and 908 bytes for 5 BTCUSDT hourly bars, in
  exactly the shape the parser expects.

**Not verified:** the backtest card as rendered (no Robolectric or Compose harness exists in this
project, and the built APK has not been installed or launched; no device is attached), any device behaviour, any live or real-money
order, the full module suite, and any interpretation of a live backtest result.

## What remains incomplete

- **The UI is unverified visually.** The card compiles and the tests behind it pass, but it has not
  been rendered on a device or emulator.
- The final candle Binance returns may still be forming; it is documented but not dropped.
- Only one strategy (`MovingAverageCrossStrategy`) plus the benchmark; no walk-forward or
  multiple-comparison correction.
- Issue #21 Phases 4 (approval gateway), 5 (persistent mission state), 6 (income/business
  development), 8 (isolated self-development end-to-end) and 9 (runtime/release) remain unstarted.

## Financial engine status

**Not implemented.** `finance/` holds a statement/mock repository only. No account connection, no
ledger, no expense/revenue tracking, no spending capability. No money was moved or authorised.

## Trading engine status

**Paper trading only, and unchanged in its risk behaviour.** `BinanceDemoTradingRepository` places
demo orders against Binance's demo endpoint; `SpotPositionCalculator` derives an average-cost position
from fills; `RiskSettings` carries position/drawdown/daily-loss limits. New: offline backtesting plus
credential-free historical candles. **No live trading path exists, no exchange credential is read by
the backtester, and real-money trading still requires explicit owner approval.** Every result is
labelled simulated; none of it is earnings.

## Income-generation status

**No revenue, no customers, no product.** `MasterMissionPolicy` seeds the income research objective
first, and Phase 6 now supplies a tested evaluator for an income idea's lawful requirements, cost,
risk and evidence — but nothing in the app can yet find, build or sell anything, and no screen calls
that evaluator. No advertising or subscription spend was authorised or made.

## Blockers

- **Nothing can be committed cleanly:** the working tree carries ~140 entries (pre-existing tracked
  modifications plus the untracked mission engine, backtest package and historical repository). Per
  project rules a commit is made only when it can be isolated and verified; that is not possible yet.
- **PRs #18/#19/#20 cannot be inspected locally:** `origin` has never been fetched, so this checkout
  has no `origin/main` and no remote-tracking branches.
- **Charter:** this directive states "The primary mission is financial independence", matching the
  income-first ordering already in `MasterMissionPolicy` and PR #20. PR #18's longevity-first ordering
  conflicts and should be cut to its skill runtime before any merge.

## Next implementation task

## Issue #21 Phase 6 — income opportunity evaluation (2026-11-21)

**Where it belongs:** income is rank 1 in `MasterMissionPolicy` (and in PR #20), and its seed already
asks for "one legitimate, lawful income opportunity with risks, costs, and evidence". Phase 6 therefore
gets the structured object that ordering needs, not a new priority.

**Added:** `android/app/src/main/java/com/aura/ai/finance/income/IncomeOpportunityPolicy.kt` —
`IncomeOpportunity`, `IncomeCost`, `IncomeRisk`/`RiskSeverity`, `IncomeEvidence`/`IncomeEvidenceKind`,
`IncomeAssessment`, `IncomeVerdict`. All `internal`. Deterministic verdict order `BLOCKED` →
`NEEDS_BUDGET` → `INSUFFICIENT_EVIDENCE` → `HIGH_RISK` → `WORTH_TESTING`. The model holds no revenue,
profit or estimate field at all, so no figure can be shown even by accident; the report opens with
"No revenue has been earned and no money has been spent."; it itemises each cost so the printed total
can be checked, and prints "Lawful requirements: none documented" instead of an empty line.

**Prohibited-claim scan (narrowed 2026-11-21):** the `guaranteed` / `risk-free` / `can't lose` scan
reads **only `IncomeOpportunity.name`**, the field that states the idea's own outcome claim. Lawful
requirements, risks and evidence are documentation about the idea, so `"Avoid guaranteed-return
schemes"`, `"Income is not guaranteed"` and `"refused a guaranteed-return offer"` no longer block it.
Inside the name the check is negation-aware per clause: `"Repair notes (no guaranteed income)"` is
allowed while `"Repair notes, guaranteed income"` is still `BLOCKED`.

**Tests:** `IncomeOpportunityPolicyTest` (20) → `./gradlew :app:testDebugUnitTest --tests
"com.aura.ai.finance.*" --offline --max-workers=1` → **BUILD SUCCESSFUL in 8m 1s**, exit 0,
**1 suite / 20 tests / 0 failures / 0 errors / 0 skipped** (`backups/issue21-phase6-income-review-tests.log`).

**Not verified / not done:** nothing calls the policy yet — no income UI, no stored opportunities (no
schema change), no customer or market data, no spend, and no revenue.

## Next implementation task

1. Surface `IncomeOpportunityPolicy` on the Finance screen (or in the income objective): let the owner
   enter an idea with its lawful requirements, costs, risks and evidence, and read the verdict. Still
   no spend path and no persistence change unless agreed.
2. Fix the trading interval row so all four choices are reachable: `TradingScreen.kt` renders
   `HistoricalInterval.values()` in a plain `Row`, and on the 411 dp Honor the `1d` chip is clipped off —
   only `15m`/`1h`/`4h` are visible or in the accessibility tree. Use a horizontally scrollable,
   wrapping or flow layout, then rebuild and re-accept.
