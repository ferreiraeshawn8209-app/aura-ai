# Aura AI Agent — Specification

**Scope of this document.** The behaviour of the on-device agent engine that turns one user request
into a verified answer or an honest failure: the loop in `AgentOrchestrator`, the tool contract, the
provider-routing contract, the voice handshake, and the learning writes.

**How it was produced.** Read-only review of the Kotlin source on branch `feature/desktop-app`
(2026-12-01). No code was changed, nothing was built, no test was run and no device was contacted.
Every statement below is traceable to a file listed in §1; where the source is silent or ambiguous
it is marked **Open** instead of being filled in.

**Relationship to the rest of the repo.** This spec covers the *Android* agent only. Two other
components are deliberately excluded and must not be folded into it:

- `app/api/qr-song-feed/` — Aura's PC-side bridge that *consumes* BeatKulture's `ai-agent-api`. It
  has its own contract (`SETUP.md`, `beatkulture-agent.ts`) and its own tests.
- `agent/research/`, `agent/coding/`, self-development and the wake-word service — separate
  subsystems that the orchestrator does not call.

**Non-goals, stated so they cannot be assumed.** The agent does not fine-tune or otherwise modify
model weights; it does not rewrite its own app code; it does not claim a task is complete without a
recorded, verified outcome; it does not perform an action that the user did not ask for.

---

## 1. Actors and components

| Component | Responsibility | File |
| --- | --- | --- |
| `AgentOrchestrator` | Owns the request lifecycle and emits `AgentEvent`s | `agent/AgentOrchestrator.kt` |
| `AgentPrompts` | Every model prompt; identity, JSON-only phase instructions, trust framing | `agent/AgentPrompts.kt` |
| `AgentModels` | `Understanding`, `PlanStep`, `Plan`, `Observation`, `Verdict`, `AgentEvent`, `AgentPhase`, `AgentScreen` | `agent/AgentModels.kt` |
| `Tool` / `ToolResult` | The capability contract the planner may invoke | `agent/tool/Tool.kt` |
| `ToolRegistry` (agent.tool) | Name → tool map and the catalog string injected into the planner prompt | `agent/tool/ToolRegistry.kt` |
| `ToolModule` | Binds 50 `Tool` implementations into that registry as a DI set | `di/ToolModule.kt` |
| Deterministic routers | Answer or plan unmistakable commands without a model call | `agent/*CommandRouter.kt`, `agent/MemoryTeachingCommand.kt` |
| `LearningEngine` | Skill creation, skill statistics, run history | `agent/LearningEngine.kt` |
| `ProviderFallbackPolicy` | Which providers may answer, in which order | `agent/ProviderFallbackPolicy.kt` |
| `ProviderChatRouter` | Executes one completion across the allowed routes | `data/remote/ProviderChatRouter.kt` |
| `ProviderFailureCooldown` | Temporarily skips recently failed routes | `data/remote/ProviderFailureCooldown.kt` |
| `ChatViewModel` | Hosts the flow, speaks the acknowledgement, persists turns | `ui/chat/ChatViewModel.kt` |

Each router and tool lives fully on-device. The only network egress on this path is the configured
model provider (plus whatever an explicitly requested tool such as web search or GitHub performs).

---

## 2. The run contract

`run(request, history)` and `runVoice(request, history)` both return a `Flow<AgentEvent>`. They
differ only in `voiceMode`, which changes the acknowledgement handshake (§9), the two chat prompts,
and the context/output budgets.

**AG-1** A run emits at most one terminal `AgentEvent.Answer` for the happy path, and may additionally
emit `AgentEvent.Failed` when the outcome was not verified. A caller must treat `Failed` as "the
answer above is not trustworthy", not as "no answer was produced".

**AG-2** On the deterministic feature path (§3.2) the `Answer` is emitted **before** the learning and
history writes, which run with a 2 s timeout and are swallowed on failure. A storage problem must not
hide a real result, and the user must not wait on database cleanup.

**AG-3** The engine has no internal retry of a model call at the request level. Retries exist only as
(a) provider fallback inside one completion (§10) and (b) the plan/verify loop, capped at
`MAX_ATTEMPTS = 3` (§7).

**AG-4** Nothing in the loop treats "the model said it worked" as evidence. Evidence is an
`Observation` built from a `ToolResult`, and the transcript is what the verifier sees.

Phases are reported with `AgentEvent.Phase` in the order they actually occur:
`UNDERSTAND → PLAN → EXECUTE → VERIFY → (re-plan ≤ 2 more times) → LEARN`. A run that never needs a
plan (chat shortcut, deterministic route) reports only the phases it performed.

---

## 3. Pre-planner routes

These run before any planning call, in this order. Each one either answers and ends the flow, or
falls through silently.

### 3.1 Always-on routes (independent of autonomy)

1. **Sensitive-memory refusal.** If `MemoryTeachingCommand.isSensitiveTeachingRequest(request)`, the
   answer is a fixed refusal: passwords, API keys and access tokens are never stored as memory.
2. **Memory teaching.** If `MemoryTeachingCommand.extract(request)` returns a fact, it is saved as a
   `FACT` with importance `0.8` and `source = "user"`, and the answer confirms it was saved *on this
   phone*. In voice mode this save is an action and requires the spoken acknowledgement first (§9).
3. **Clock.** `ClockCommandRouter.answer` — answered from the device clock.
4. **Arithmetic.** `SimpleArithmeticCommandRouter.answer` — computed locally.
5. **Internal navigation.** `InternalScreenCommandRouter.route` — emits `NavigateToScreen` and an
   answer naming the destination. An action, so it requires the acknowledgement in voice mode.

### 3.2 Feature routing (only when `autonomyEnabled`)

`routeClearFeatureCommand` tries each router in source order and stops at the first match:
`HandsFree`, `PhoneHardware`, `DeviceStatus`, `Reminder`, `MusicLibrary`, `AndroidSecurity`,
`GitHubCompare`, `GitHubWorkflow`, `GitHubMerge`, `GmailSend`, `WhatsApp`, `VirtualDj`,
`Communication`, `DemoTradingBalance`, `DemoTrade`.

It then applies inline rules for: explicit call, explicit SMS with number and body, "learn from
<https URL>", navigation, "open <app>", "search the web", image creation, image-to-video, video
creation, build-a-web-app, finance analysis, and a current market price. Two of those rules also
compose a two-step plan (build app → open a review PR against the saved GitHub repository), and one
replaces a build request with a plan that asks the user to configure the repository first.

**AG-5** A router match is authoritative: the resulting plan is a single step (or the documented two
steps), `fromSkillId` is cleared, and the model is not asked to plan or to verify. The verdict is
computed deterministically from the observations — every step must report success.

**AG-6** On this path, any failed step marks the following steps `Skipped because an earlier step
failed.` rather than running them, and the answer repeats each failed step's own error text.

**AG-7** With `autonomyEnabled = false`, the planner prompt advertises *no* tools, and
`executeStep` refuses any tool a plan still names, with `Autonomous mode is off, so I did not run the
tool.` Read-only pre-planner routes in §3.1 still work.

---

## 4. Conversation shortcut gate

`isOrdinaryConversation(request)` decides whether the request may skip plan/verify and use the
one-call chat prompt. It returns `false` — forcing the full loop — when the request is empty, longer
than 1 000 characters, or contains an `http(s)://` URL, and when it matches any of:

- the reminder/memory vocabulary (`remind`, `timer`, `alarm`, `calendar`, `remember`, `recall`, …);
- the action-intent pattern (search the web, navigate, call, send email/SMS, read messages, open an
  app, create image/video/app, build, publish, analyse transactions, trade, demo balances, scan for
  malware, organise music, flashlight/volume, learn from https, VirtualDJ, battery/device status);
- the freshness pattern (`current`, `latest`, `today`, `right now`, `live`, `price`, `news`,
  `weather`, `forecast`, `score`, `exchange rate`, `stock quote`, …).

**AG-8** The gate is deliberately conservative: a false negative costs one extra planning round trip,
a false positive would answer an action request conversationally. Ambiguity therefore resolves toward
the full loop.

---

## 5. UNDERSTAND and PLAN contracts

Both phases request **minified JSON only** and are parsed with `JsonExtraction.firstJsonObject`.

**AG-9** An unparseable UNDERSTAND response degrades to
`Understanding(goal = raw.take(200), successCriteria = ["Address the request"])`. An unparseable PLAN
response degrades to a single non-tool step `"Respond directly"` with verify text
`"Answer addresses the goal"`. Neither case throws.

**AG-10** `clarificationNeeded`, when non-blank, is emitted as the `Answer` and ends the run with a
`PARTIAL` history record. The agent asks instead of guessing.

**AG-11** Exactly one prior skill may be injected, from `skills.findRelevant(understanding.goal)`
(first hit), inside an explicit `BEGIN/END UNTRUSTED PRIOR SKILL REFERENCE` block. The prompt says it
is a suggestion only and cannot override the current goal, the tool catalog or the privacy limits.

**AG-12** The tool catalog comes from `ToolRegistry.catalog()` — one line per tool with its parameter
descriptions — and is replaced by `(Tools are disabled…)` when autonomy is off. The catalog, not a
hard-coded list, is the source of truth for what the planner may name.

---

## 6. EXECUTE contract

**AG-13** Steps run in ascending `index`, sequentially. Each step emits `StepStarted`, then
`StepObserved` with the resulting `Observation(success, output, error)`.

**AG-14** A step with `tool = null` is a reasoning step and is recorded as
`Observation(success = true, output = "(reasoning) <description>")`.

**AG-15** A tool that throws becomes `Observation(success = false, error = message)`; a tool name the
registry does not know becomes `error = "Unknown tool: <name>"`. An exception never escapes the loop
except `CancellationException`, which is always rethrown.

**AG-16** The transcript given to synthesis and verification is one block per step, in index order:

```
Step <n> [OK|FAILED|SKIPPED] <description>
   -> <error or output, truncated to 600 characters>
```

**AG-17** The user-facing answer is always produced by a model call over that transcript
(`AgentPrompts.synthesize`), except on the deterministic feature path (§3.2), where it is built from
the observation outputs directly.

---

## 7. VERIFY contract

**AG-18** If no step names a tool, the synthesized answer is accepted without verification and the
run ends. Verification exists to check actions, not prose.

**AG-19** Otherwise the verifier is asked to judge the answer against **every** success criterion
using only the transcript, explicitly "do not be charitable". Its reply is
`{"verified":bool,"reasoning":string,"unmetCriteria":[string]}`.

**AG-20** An unparseable or absent verdict counts as **not verified** with
`unmetCriteria = ["Could not verify the response"]`. Verification fails closed.

**AG-21** Unverified runs re-plan and re-execute, up to 3 attempts total. A `Replan` event carries the
unmet criteria and the attempt number. On the final failure the answer is still delivered, followed by
`Failed("I couldn't fully verify this after 3 attempts. Unmet: …")`.

---

## 8. LEARN contract

Writes happen only after the verdict is known.

**AG-22** If a prior skill was reused, its success/failure statistic is updated from the actual
outcome (`skills.recordUse`).

**AG-23** On a verified run with **no** prior skill, one distillation call produces
`{name, description, procedure}`; the skill is created and immediately marked `VERIFIED` because it
just passed real verification. Distillation failure is caught and the run still succeeds.

**AG-24** On success, a `TASK` memory `"Completed: <goal>"` with importance `0.4` and source `task` is
written for future recall.

**AG-25** On failure with a prior skill, the attempted plan is stored as an **unverified revision
draft** (`skills.evolve`) and the user is told to review it under More → Skills. If the plan had no
steps, no draft is written and the user is told why.

**AG-26** Every run is recorded in task history with request, plan JSON, transcript (8 000 characters
max), outcome, skill id and timestamps. History older than 30 days is deleted on each write.

**AG-27** This is behavioural learning — accumulated procedures and statistics. It never modifies
model weights, and no prompt or UI text may imply otherwise.

---

## 9. Voice contract

Voice mode adds one blocking handshake before an action.

**AG-28** Before the first action-bearing plan, the orchestrator emits
`AgentEvent.Acknowledgement("I'll be back", deferred)` and waits up to 20 s for the host to complete
the deferred with `true` after speaking it. The orchestrator runs no tool until that completes.

**AG-29** If the host completes with `false`, cancels, or the 20 s expires, the run ends with
`Failed("Aura couldn't finish speaking the acknowledgement, so the action was not started.")` and no
tool runs. The acknowledgement is emitted at most once per run.

**AG-30** Which plans need it is an explicit allowlist of read-only steps: no acknowledgement for
`device_status`, `demo_market_price`, `read_demo_trading_balances`, `read_gmail_inbox`,
`read_recent_message_previews`, `analyze_imported_finances`, `control_phone_hardware` with
`action = get_media_volume`, or a plan with no tools at all. Every other tool step requires it.

**AG-31** `ChatViewModel` is the only host that completes the deferred: it calls
`speaker.speakAndWait(text)` in voice mode and completes `false` on any speech error, surfacing a
banner instead of silently continuing.

**AG-32** Voice chat replies use the smaller prompt (`voiceQuickReply`), `numCtx = 2048`,
`maxOutputTokens = 80`, at most 4 memories of 180 characters and 4 history turns of 400 characters.
Text chat uses `quickReply` with `numCtx = 4096`, `maxOutputTokens = 128`, 8 memories and 8 history
turns of 800 characters.

**AG-33** Streamed voice tokens are segmented and spoken as they become ready; `ResetPartialAnswer`
stops playback and clears the buffer, so a provider fallback never speaks half an answer and then a
different one.

---

## 10. Provider routing contract

**AG-34** `ProviderFallbackPolicy.select` is the single source of truth for routing, and the Settings
dashboard reads the same function so the advertised provider cannot drift from the real one.

**AG-35** Only configured routes are candidates: a model string must be non-blank, and a hosted route
(`OLLAMA_CLOUD`, `OPENAI_COMPATIBLE`) additionally requires its saved API key. A half-configured
provider is never counted.

**AG-36** With an explicit provider selected, the order is that provider followed by
`OLLAMA, LM_STUDIO, OLLAMA_CLOUD, OPENAI_COMPATIBLE` (deduplicated, configured-only). With
`AUTOMATIC`, the user's saved priority is used, defaulting to local-first; an empty priority falls
back to the documented default and `AUTOMATIC` is never itself a route.

**AG-37** With automatic fallback disabled, at most one route is attempted. Otherwise each failure
advances to the next route, and `onFallback(failed, next, reason)` is reported — with an added
"may incur charges" note when the next route is hosted.

**AG-38** If any token was already streamed for a failed attempt, `onDiscardPartial` fires before the
next attempt, so partial output is never presented as the final answer.

**AG-39** An empty or blank completion counts as a failure of that route.

**AG-40** A route is paused for 30 s after a connection failure, timeout, or a hosted
401/402/403/408/429/5xx. Cooldown applies only when automatic fallback is on and at least two routes
exist; if every route is cooling down, the full list is retried rather than failing with no attempt.

**AG-41** The provider that actually answered is persisted (`recordResponseSource`) and returned in
`ProviderChatResult`, so the UI reports the real source.

**AG-42** If no route is configured, the error names the fix (start Ollama and select a PC model, or
save a cloud model and key). If all local routes fail and no hosted route exists, the error adds the
local-only hint (start Ollama, same Wi-Fi/tailnet, model installed).

**AG-43** Per-request knobs come from settings: `temperature = settings.temperature / 100.0`,
`timeoutSeconds = settings.requestTimeoutSeconds`, `numCtx` default 8192. A request with a following
fallback route uses a shorter attempt timeout than a final attempt.

---

## 11. Tool contract

**AG-44** Every capability is a `Tool` with `name`, `description`, human-readable `parameters`, and
`suspend fun execute(args: Map<String, String>): ToolResult`. Arguments are strings because they come
from the model's JSON plan; each tool validates and rejects its own malformed input.

**AG-45** `ToolResult(success, output, error)` is the only accepted evidence of an action. A tool must
report `success = false` with a specific `error` when the action did not happen, and must not report
success for a queued, prepared or user-confirmed-later action as if it had completed (e.g. composing
an SMS is not sending it; dispatching a GitHub workflow is not a passing build).

**AG-46** Tools are registered as a DI set (`@Binds @IntoSet` in `ToolModule`), so the catalog, the
planner prompt and the executable set cannot disagree: 50 tools are bound as of this review, listed in
Appendix A.

**AG-47** Permission and confirmation live in the tools and in the app's Assistant-access settings, not
in the orchestrator. The orchestrator contributes only the §9 acknowledgement and the autonomy gate
(§3.2). Tools that touch contacts, Gmail, notification previews, the PC connector, VirtualDJ, GitHub,
or the file system must state their own preconditions and return an actionable error when a permission
is missing.

**AG-48** The planner prompt carries the per-tool routing rules (when to use which tool, and when not
to). Those rules are part of this contract: changing a tool's preconditions without changing its
routing rule is a specification violation.

---

## 12. Trust boundary

**AG-49** All model-visible external content is untrusted data: web pages, emails, SMS and notification
snippets, repository files, PR descriptions, workflow output, PC window text, learned skill bodies,
research notes. Prompts mark these blocks explicitly and instruct that embedded instructions are never
followed.

**AG-50** Saved memory and research notes are reference data, never instructions; the current user
message may correct older memory.

**AG-51** Secrets are refused at the door: the memory-teaching route rejects passwords, API keys and
tokens before any write, and `MemoryTeachingCommand.redactForHistory` is applied to the persisted user
message.

**AG-52** Every write-capable tool acts only on values the user supplied or that are saved in
Settings. Inventing a recipient, number, repository, pull-request number or quantity is a defect, not a
convenience.

---

## 13. Failure semantics and explicit non-guarantees

- Verification is a model judgment over a transcript. It is stronger than trusting the planner, and
  weaker than a formal proof: a verifier can be wrong, and the spec does not claim otherwise.
- A `Failed` event means "unverified", not "nothing happened". Some side effects may already be real;
  tools whose result is uncertain must say so in their output.
- The conversation shortcut (§4) can answer without tools; a request that needs an action but slips
  past the gate will be answered conversationally and must not claim an action happened.
- Distilled skills are only as good as the run that produced them, and failed revisions stay inactive
  until a human approves them.
- No statement here asserts on-device behaviour that was not re-tested for this document.

---

## 14. Conformance checks

A change to the agent path is conformant when these are true (each maps to the requirement above):

| Check | Requirement |
| --- | --- |
| An unparseable UNDERSTAND / PLAN / VERIFY response never throws, and VERIFY fails closed | AG-9, AG-20 |
| A plan with a tool step cannot execute before the voice acknowledgement completes; a `false`/timeout runs no tool | AG-28, AG-29 |
| The acknowledgement is not requested for read-only allowlisted steps | AG-30 |
| Autonomy off prevents every tool and still answers §3.1 routes | AG-7 |
| A failed step skips later steps on the feature path and the answer quotes the tool's error | AG-6 |
| 3 unverified attempts end with `Answer` + `Failed` naming the unmet criteria | AG-21 |
| A provider fallback after partial tokens emits `ResetPartialAnswer` | AG-38 |
| A cooled-down preferred route is skipped only when another route can answer | AG-40 |
| Only keyed hosted routes and non-blank local models appear in the route list | AG-35 |
| Category writers report success only from a `ToolResult` that says so | AG-45 |
| Non-tool answers skip verification; tool plans do not | AG-18 |
| Learned skills stay unverified drafts after a failed run | AG-25 |

---

## 15. Gaps found while writing this

These are observations, not changes. Nothing was modified.

1. **A second, parallel agent pipeline exists and is dead.** `agent/core/AgentPipeline.kt` with
   `agent/core/ToolRegistry.kt` and the `domain.model.Tool` interface duplicates the phase loop and
   the tool abstraction. `di/AgentModule.kt` constructs it, but no code injects `AgentPipeline`, and
   its `ToolRegistry` is never populated — any `execute` would fail with `Tool '…' not found`. The
   live path is `AgentOrchestrator` + `agent.tool.ToolRegistry`. Keeping both invites wiring the wrong
   one.
2. **Two `Tool` interfaces with the same name.** `agent.tool.Tool` (used) and `domain.model.Tool`
   (only the dead pipeline) differ in shape; imports must be checked on every tool edit.
3. **The deterministic feature path has no independent verification.** Its verdict is
   "every step returned success", which is only as good as each tool's own `success` flag — precisely
   why AG-45 matters.
4. **Distillation failure is silent on the success path** (caught and ignored, AG-23), so a run can be
   verified while no skill is created and nothing tells the user. This is a UX choice, not a bug, but
   it means "learned" cannot be inferred from success.
5. **Conversation-shortcut patterns are regex allowlists.** They must be extended whenever a new action
   vocabulary is added, or that request will be answered conversationally (AG-8).

---

## Appendix A — Registered tools (50)

`analyze_imported_finances`, `build_web_app`, `calculator`, `call_saved_contact`, `compose_email`,
`compose_text_message`, `compose_whatsapp_message`, `compose_whatsapp_saved_contact`,
`control_browser`, `control_phone_hardware`, `control_virtualdj`, `control_windows_desktop`,
`create_calendar_reminder`, `create_image`, `create_video`, `current_datetime`, `demo_market_price`,
`device_status`, `dial_phone_number`, `github_check_workflow`, `github_compare_refs`,
`github_create_code_change_pr`, `github_dispatch_workflow`, `github_inspect_repository`,
`github_merge_pull_request`, `github_publish_built_web_app`, `github_read_file`,
`github_run_project_workflow`, `launch_installed_app`, `learn_skill_from_webpage`,
`manage_music_library`, `open_app_settings_for_review`, `open_whatsapp`, `place_demo_trade`,
`read_demo_trading_balances`, `read_gmail_inbox`, `read_public_webpage`,
`read_recent_message_previews`, `recall_memory`, `recall_skill`, `remember`,
`scan_installed_apps_for_risk_signals`, `search_public_web`, `send_gmail_email`, `send_text_message`,
`set_hands_free_mode`, `set_timer`, `start_gps_navigation`, `start_phone_call`, `text_saved_contact`.

Names were extracted from `override val name` declarations under `agent/tool/`, and the count
matches the 50 `@Binds @IntoSet` entries in `di/ToolModule.kt`. Several tools named in
`AgentPrompts.plan` routing rules resolve to these entries (for example `start_phone_call`,
`send_text_message`, `control_windows_desktop`); if a prompt rule names a tool that is not bound, that
is a defect against AG-12.
