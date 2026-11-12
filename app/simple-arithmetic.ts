const numberWords: Record<string, number> = {
  zero: 0, one: 1, two: 2, three: 3, four: 4, five: 5, six: 6, seven: 7, eight: 8, nine: 9,
  ten: 10, eleven: 11, twelve: 12, thirteen: 13, fourteen: 14, fifteen: 15, sixteen: 16,
  seventeen: 17, eighteen: 18, nineteen: 19, twenty: 20,
}

// Speech recognizers can confuse short number words, especially with regional
// accents. These aliases are only considered after an arithmetic expression
// has matched, so ordinary conversation is not rewritten.
const spokenNumberAliases: Record<string, number> = {
  won: 1,
  to: 2,
  too: 2,
  tree: 3,
  for: 4,
  fine: 5,
  fife: 5,
  sicks: 6,
  ate: 8,
}

function parseNumber(value: string): number | null {
  const normalized = value.trim()
  if (Object.hasOwn(numberWords, normalized)) return numberWords[normalized]
  if (Object.hasOwn(spokenNumberAliases, normalized)) return spokenNumberAliases[normalized]
  if (!/^[+-]?\d{1,12}(?:\.\d{1,8})?$/.test(normalized)) return null
  const parsed = Number(normalized)
  return Number.isFinite(parsed) ? parsed : null
}

/** Answer a short, unambiguous calculation locally so voice does not wait for a model. */
export function simpleArithmeticAnswer(request: string): string | null {
  const text = request.trim().toLocaleLowerCase()
    .replace(/^(?:(?:yo|hey)[, ]+){1,3}/, '')
    .replace(/\s+/g, ' ')
  const match = /^(?:(?:what(?:'s| is)|calculate|compute|solve)\s+)?(.+?)\s+(plus|add|\+|minus|subtract|−|-|times|multiplied by|\*|x|×|divided by|over|\/|÷)\s+(.+?)\??$/.exec(text)
  if (!match) return null
  const left = parseNumber(match[1])
  const right = parseNumber(match[3])
  if (left === null || right === null) return null
  const operator = match[2]
  if (['divided by', 'over', '/', '÷'].includes(operator) && right === 0) {
    return 'Division by zero is undefined.'
  }
  const result = ['plus', 'add', '+'].includes(operator) ? left + right
    : ['minus', 'subtract', '−', '-'].includes(operator) ? left - right
      : ['times', 'multiplied by', '*', 'x', '×'].includes(operator) ? left * right
        : ['divided by', 'over', '/', '÷'].includes(operator) ? left / right
          : Number.NaN
  return Number.isFinite(result) ? String(Number(result.toPrecision(12))) : null
}
