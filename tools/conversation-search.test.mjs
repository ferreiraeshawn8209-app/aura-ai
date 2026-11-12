import assert from 'node:assert/strict'
import test from 'node:test'
import { conversationMatchesSearch, normalizeConversationSearchText } from '../app/conversation-search.ts'

test('matches spoken number words against saved digits', () => {
  const conversation = {
    title: 'what is 5 plus 5?',
    messages: [
      { content: 'what is 5 plus 5?' },
      { content: '10' },
    ],
  }

  assert.equal(conversationMatchesSearch(conversation, 'five plus five'), true)
  assert.equal(conversationMatchesSearch(conversation, 'ten'), true)
  assert.equal(conversationMatchesSearch(conversation, 'what is 5 plus 5'), true)
})

test('normalizes compound spoken numbers without matching inside ordinary words', () => {
  assert.equal(normalizeConversationSearchText('twenty-one'), '21')
  assert.equal(normalizeConversationSearchText('eighty seven'), '87')
  assert.equal(conversationMatchesSearch({ title: 'someone asked', messages: [] }, 'one'), false)
})

