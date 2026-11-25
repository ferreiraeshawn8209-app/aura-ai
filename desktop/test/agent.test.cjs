'use strict'

const assert = require('node:assert/strict')
const test = require('node:test')
const { runTurn, parseArguments, MAX_TOOL_ROUNDS } = require('../electron/agent.cjs')

const SETTINGS = { providerMode: 'local', ollamaModel: 'qwen3:1.7b' }
const VAULT = { get: () => '' }
const MESSAGES = [{ role: 'user', content: 'What time is it?' }]

function fakeTools(entries = [{ id: 'clock.now', callName: 'clock_now', name: 'Current date and time', risk: 'low' }]) {
  return {
    definitions: () => [
      {
        type: 'function',
        function: { name: 'clock_now', description: 'Clock', parameters: { type: 'object', properties: {}, required: [] } },
      },
    ],
    resolve: (name) => entries.find((tool) => tool.id === name || tool.callName === name) ?? null,
  }
}

/** Records every transcript the model was sent, as a snapshot rather than a live reference. */
function scriptedChat(results) {
  const seen = []
  const chat = async ({ messages }) => {
    seen.push(JSON.parse(JSON.stringify(messages)))
    const next = results.shift()
    if (!next) throw new Error('the model was called more times than the test expected')
    return { provider: 'ollama', model: 'qwen3:1.7b', fellBack: false, routeReason: 'local Ollama', ...next }
  }
  return { chat, seen }
}

test('a turn without tool calls streams the reply unchanged', async () => {
  const { chat, seen } = scriptedChat([{ text: 'It is noon.' }])
  const deltas = []
  let runnerCalls = 0
  const result = await runTurn({
    chat,
    toolRunner: async () => {
      runnerCalls += 1
      return { ok: true }
    },
    settings: SETTINGS,
    vault: VAULT,
    messages: MESSAGES,
    tools: fakeTools(),
    onDelta: (delta) => deltas.push(delta),
  })
  assert.equal(result.text, 'It is noon.')
  assert.equal(result.provider, 'ollama')
  assert.deepEqual(result.toolRuns, [])
  assert.equal(runnerCalls, 0)
  assert.equal(seen.length, 1)
  assert.deepEqual(seen[0], MESSAGES)
})

test('a requested tool runs and its result is fed back for the final answer', async () => {
  const { chat, seen } = scriptedChat([
    { text: 'Checking. ', toolCalls: [{ id: 'call_1', name: 'clock_now', arguments: '{}' }] },
    { text: 'It is noon.' },
  ])
  const runnerCalls = []
  const events = []
  const result = await runTurn({
    chat,
    toolRunner: async (call) => {
      runnerCalls.push(call)
      return { ok: true, result: { local: '12:00' } }
    },
    settings: SETTINGS,
    vault: VAULT,
    messages: MESSAGES,
    tools: fakeTools(),
    onToolEvent: (event) => events.push(event.phase),
  })

  assert.equal(result.text, 'Checking. It is noon.')
  assert.equal(result.toolRuns.length, 1)
  assert.equal(result.toolRuns[0].status, 'ok')
  assert.equal(runnerCalls.length, 1)
  assert.equal(runnerCalls[0].toolId, 'clock.now')
  assert.deepEqual(runnerCalls[0].args, {})

  const followUp = seen[1]
  const assistant = followUp.find((message) => message.role === 'assistant')
  assert.equal(assistant.toolCalls[0].name, 'clock_now')
  const toolMessage = followUp.find((message) => message.role === 'tool')
  assert.equal(toolMessage.toolName, 'clock_now')
  assert.equal(toolMessage.toolCallId, 'call_1')
  assert.match(toolMessage.content, /untrusted data/i)
  assert.match(toolMessage.content, /12:00/)
  assert.deepEqual(events, ['call', 'result'])
})

test('an unknown tool is reported to the model instead of being run', async () => {
  const { chat, seen } = scriptedChat([
    { text: '', toolCalls: [{ id: 'call_9', name: 'shell_exec', arguments: '{}' }] },
    { text: 'I cannot do that.' },
  ])
  let runnerCalls = 0
  const result = await runTurn({
    chat,
    toolRunner: async () => {
      runnerCalls += 1
      return { ok: true }
    },
    settings: SETTINGS,
    vault: VAULT,
    messages: MESSAGES,
    tools: fakeTools(),
  })
  assert.equal(runnerCalls, 0)
  assert.equal(result.toolRuns[0].status, 'error')
  assert.match(result.toolRuns[0].error, /no tool called/)
  assert.match(seen[1].find((message) => message.role === 'tool').content, /no tool called/)
})

test('invalid tool arguments are reported and the tool is not run', async () => {
  const { chat, seen } = scriptedChat([
    { text: '', toolCalls: [{ id: 'call_2', name: 'clock_now', arguments: '{"unterminated":' }] },
    { text: 'That failed.' },
  ])
  let runnerCalls = 0
  const result = await runTurn({
    chat,
    toolRunner: async () => {
      runnerCalls += 1
      return { ok: true }
    },
    settings: SETTINGS,
    vault: VAULT,
    messages: MESSAGES,
    tools: fakeTools(),
  })
  assert.equal(runnerCalls, 0)
  assert.equal(result.toolRuns[0].status, 'error')
  assert.match(result.toolRuns[0].error, /not valid JSON/)
  assert.match(seen[1].find((message) => message.role === 'tool').content, /not valid JSON/)
})

test('a denied tool ends the turn without asking the model again', async () => {
  const { chat } = scriptedChat([{ text: '', toolCalls: [{ id: 'call_3', name: 'notes_save', arguments: '{"text":"hi"}' }] }])
  let runnerCalls = 0
  const result = await runTurn({
    chat,
    toolRunner: async () => {
      runnerCalls += 1
      return { denied: true }
    },
    settings: SETTINGS,
    vault: VAULT,
    messages: MESSAGES,
    tools: fakeTools([{ id: 'notes.save', callName: 'notes_save', name: 'Save a note', risk: 'confirm' }]),
  })
  assert.equal(runnerCalls, 1)
  assert.equal(result.deniedTool, 'notes.save')
  assert.match(result.text, /because it was not approved/)
  assert.equal(result.toolRuns[0].status, 'denied')
})

test('the loop stops after the configured number of tool rounds', async () => {
  let index = 0
  const chat = async () => ({
    provider: 'ollama',
    model: 'qwen3:1.7b',
    text: '',
    toolCalls: [{ id: `call_${(index += 1)}`, name: 'clock_now', arguments: '{}' }],
  })
  const result = await runTurn({
    chat,
    toolRunner: async () => ({ ok: true, result: { iso: 'now' } }),
    settings: SETTINGS,
    vault: VAULT,
    messages: MESSAGES,
    tools: fakeTools(),
    maxRounds: 1,
  })
  assert.equal(result.stoppedReason, 'round_limit')
  assert.match(result.text, /stopped after 1 tool rounds/)
  assert.equal(result.toolRuns.length, 1)
  assert.equal(MAX_TOOL_ROUNDS, 4)
})

test('a turn stops once the per-turn tool-call budget is spent', async () => {
  const nineCalls = Array.from({ length: 9 }, (_value, index) => ({
    id: `call_${index}`,
    name: 'clock_now',
    arguments: '{}',
  }))
  const chat = async () => ({ provider: 'ollama', model: 'qwen3:1.7b', text: '', toolCalls: nineCalls })
  const result = await runTurn({
    chat,
    toolRunner: async () => ({ ok: true, result: { iso: 'now' } }),
    settings: SETTINGS,
    vault: VAULT,
    messages: MESSAGES,
    tools: fakeTools(),
  })
  assert.equal(result.stoppedReason, 'call_limit')
  assert.equal(result.toolRuns.length, 8)
  assert.match(result.text, /stopped after 8 tool calls/)
})

test('a large tool result is clipped and labelled before it reaches the model', async () => {
  const { chat, seen } = scriptedChat([
    { text: '', toolCalls: [{ id: 'call_4', name: 'clock_now', arguments: '{}' }] },
    { text: 'Done.' },
  ])
  await runTurn({
    chat,
    toolRunner: async () => ({ ok: true, result: { blob: 'x'.repeat(20_000) } }),
    settings: SETTINGS,
    vault: VAULT,
    messages: MESSAGES,
    tools: fakeTools(),
  })
  const content = seen[1].find((message) => message.role === 'tool').content
  assert.ok(content.length < 4200, `tool result was ${content.length} characters`)
  assert.match(content, /untrusted data/i)
  assert.match(content, /…$/)
})

test('tool arguments must parse to a JSON object', () => {
  assert.deepEqual(parseArguments('{"text":"hi"}'), { ok: true, value: { text: 'hi' } })
  assert.deepEqual(parseArguments(''), { ok: true, value: {} })
  assert.equal(parseArguments('[1,2]').ok, false)
  assert.equal(parseArguments('nonsense').ok, false)
})
