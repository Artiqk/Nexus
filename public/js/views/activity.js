/** Graphique : commandes terminées, minute par minute, sur la dernière heure. */
import { h, patch } from '../core/dom.js'
import { now, plural } from '../core/format.js'
import { state } from '../core/state.js'

const root = document.getElementById('activity')
const MINUTES = 60
let hovered = null

export function renderActivity() {
  if (!state.ready) return
  const current = Math.floor(now() / 60000)
  const bars = Array.from({ length: MINUTES }, (_, i) => {
    const minute = current - MINUTES + 1 + i
    return { minute, ...(state.activity.get(minute) ?? { done: 0, failed: 0 }) }
  })
  const total = bars.reduce((sum, bar) => ({ done: sum.done + bar.done, failed: sum.failed + bar.failed }), { done: 0, failed: 0 })
  const top = Math.max(4, ...bars.map((bar) => bar.done + bar.failed))
  const shown = bars.find((bar) => bar.minute === hovered)
  const time = (minute) => new Date(minute * 60000).toLocaleTimeString('en-GB', { hour: '2-digit', minute: '2-digit' })

  patch(root, [
    h('div', { class: 'activity-head' },
      h('h2', {}, 'Last hour'),
      h('p', { class: 'legend' },
        h('span', { class: 'key done' }), `${plural(total.done, 'succeeded', 'succeeded')}`,
        h('span', { class: 'key failed' }), `${plural(total.failed, 'failed', 'failed')}`)),
    h('div', { class: 'chart' },
      h('span', { class: 'scale' }, String(top)),
      h('div', { class: 'bars' }, bars.map((bar) => h('div', { class: `bar${bar.minute === hovered ? ' on' : ''}`, 'data-minute': bar.minute },
        bar.failed ? h('i', { class: 'failed', style: { height: `${(bar.failed / top) * 100}%` } }) : null,
        bar.done ? h('i', { class: 'done', style: { height: `${(bar.done / top) * 100}%` } }) : null)))),
    h('p', { class: 'axis' },
      shown
        ? h('span', { class: 'reading' }, `${time(shown.minute)}: ${plural(shown.done, 'succeeded', 'succeeded')}, ${plural(shown.failed, 'failed', 'failed')}`)
        : [h('span', {}, time(bars[0].minute)), h('span', {}, 'Finished commands per minute'), h('span', {}, 'now')]),
  ])
}

root.addEventListener('pointerover', (event) => {
  const bar = event.target.closest('.bar')
  hovered = bar ? Number(bar.dataset.minute) : null
  renderActivity()
})
root.addEventListener('pointerleave', () => { hovered = null; renderActivity() })
