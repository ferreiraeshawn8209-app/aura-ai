import assert from 'node:assert/strict'
import test from 'node:test'
import { parseSafeWebsiteUrl } from '../app/api/windows-control/website-url.ts'

test('accepts http and https URLs without rewriting their path', () => {
  assert.equal(parseSafeWebsiteUrl('https://example.com/shop').toString(), 'https://example.com/shop')
  assert.equal(parseSafeWebsiteUrl('http://localhost:3000/').toString(), 'http://localhost:3000/')
})

test('rejects script, file, and protocol-relative URLs', () => {
  for (const value of ['javascript:alert(1)', 'file:///C:/Windows', '//example.com']) {
    assert.equal(parseSafeWebsiteUrl(value), null)
  }
})

test('rejects credentials, control characters, and unbound addresses', () => {
  for (const value of [
    'https://user:password@example.com',
    'https://example.com\n--proxy-bypass',
    'http://0.0.0.0:3000',
    'http://[::]:3000',
    'https://' + 'a'.repeat(2049) + '.com',
  ]) {
    assert.equal(parseSafeWebsiteUrl(value), null)
  }
})
