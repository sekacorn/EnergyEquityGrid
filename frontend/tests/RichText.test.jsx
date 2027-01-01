import { expect, it } from 'vitest'
import { renderSafeRichText } from '../src/utils/html'

it('keeps basic formatting for chat and troubleshooting without attributes', () => {
  expect(renderSafeRichText('<p class="note">**Tip** <em>today</em></p>'))
    .toBe('<p><strong>Tip</strong> <em>today</em></p>')
})

it('discards embedded media and retains the text of links', () => {
  const text = '<ul><li><a href="/example">Guide</a><img alt="chart" /></li></ul>'
  expect(renderSafeRichText(text)).toBe('<ul><li>Guide</li></ul>')
  expect(renderSafeRichText(null)).toBe('')
})
