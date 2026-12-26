import { render, screen, within } from '@testing-library/vue'
import userEvent from '@testing-library/user-event'
import { nextTick } from 'vue'
import { expect, it, vi } from 'vitest'
import App from './App.vue'
import { api } from './api'
import type { Recipe } from './types'

vi.mock('./api', async () => {
  const actual = await vi.importActual<typeof import('./api')>('./api')
  return { ...actual, api: { recipes: vi.fn(), plans: vi.fn() } }
})

it('zeigt nur Rezeptnamen und öffnet Zutaten sowie geordnete Zubereitung in den Details', async () => {
  const user = userEvent.setup()
  const recipe: Recipe = {
    id: 'r1', version: 1, name: 'Gemüsepfanne', portions: '2',
    instructions: 'Gemüse schneiden.\r\n\r\nGemüse garen.', sourceUrl: '', sourceNote: '',
    ingredients: [{ name: 'Paprika', amount: '2', unit: 'Stück' }],
  }
  vi.mocked(api.recipes).mockResolvedValueOnce([recipe])
  render(App)

  await screen.findByRole('button', { name: 'Gemüsepfanne' })
  expect(screen.queryByText(/Paprika/)).not.toBeInTheDocument()
  expect(screen.queryByText(/Gemüse schneiden/)).not.toBeInTheDocument()
  expect(screen.queryByText(/2 Portionen/)).not.toBeInTheDocument()

  await user.click(screen.getByRole('button', { name: 'Gemüsepfanne' }))
  expect(screen.getByText('Paprika · 2 Stück')).toBeInTheDocument()
  const steps = within(screen.getByRole('list', { name: 'Zubereitung' })).getAllByRole('listitem')
  expect(steps.map((step) => step.textContent)).toEqual(['Gemüse schneiden.', 'Gemüse garen.'])
  await user.click(screen.getByRole('button', { name: 'Rezept bearbeiten' }))
  expect(screen.getByLabelText('Rezeptname')).toHaveValue('Gemüsepfanne')
  await user.click(screen.getByRole('button', { name: 'Zurück zum Rezept' }))
  expect(screen.getByRole('heading', { name: 'Zubereitung' })).toBeInTheDocument()
  await user.click(screen.getByRole('button', { name: 'Zurück zur Rezeptliste' }))
  expect(screen.getByRole('button', { name: 'Gemüsepfanne' })).toBeInTheDocument()
  expect(screen.queryByText(/Paprika/)).not.toBeInTheDocument()
})

it('aktualisiert die Rezeptliste nach Rückkehr aus der Wochenplanung', async () => {
  const user = userEvent.setup()
  const original: Recipe = {
    id: 'r1', version: 0, name: 'Alter Stand', portions: '4',
    instructions: 'Zubereiten', sourceUrl: '', sourceNote: '',
    ingredients: [{ name: 'Tomaten', amount: '400', unit: 'g' }],
  }
  const changed = { ...original, version: 1, name: 'Neuer Stand' }
  vi.mocked(api.recipes).mockResolvedValueOnce([original]).mockResolvedValue([changed])
  vi.mocked(api.plans).mockResolvedValue([])
  render(App)
  await screen.findByRole('heading', { name: 'Alter Stand' })
  await user.click(screen.getByRole('button', { name: 'Wochenplanung' }))
  await screen.findByRole('heading', { name: 'Wochenplan erstellen' })
  await user.click(screen.getByRole('button', { name: 'Rezepte' }))
  expect(await screen.findByRole('heading', { name: 'Neuer Stand' })).toBeInTheDocument()
})

it('verwirft verspätete ältere Rezeptantworten nach Rückkehr über die Startseite', async () => {
  const user = userEvent.setup()
  const original: Recipe = {
    id: 'r1', version: 0, name: 'Alter Stand', portions: '4',
    instructions: 'Zubereiten', sourceUrl: '', sourceNote: '',
    ingredients: [{ name: 'Tomaten', amount: '400', unit: 'g' }],
  }
  const changed = { ...original, version: 1, name: 'Neuer Stand' }
  let resolveOriginal!: (recipes: Recipe[]) => void
  const pending = new Promise<Recipe[]>((resolve) => { resolveOriginal = resolve })
  vi.mocked(api.recipes)
    .mockReturnValueOnce(pending)
    .mockResolvedValue([changed])
  vi.mocked(api.plans).mockResolvedValue([])
  render(App)
  await user.click(screen.getByRole('button', { name: 'Wochenplanung' }))
  await user.click(screen.getByRole('link', { name: 'Zur Startseite' }))
  expect(await screen.findByRole('heading', { name: 'Neuer Stand' })).toBeInTheDocument()
  resolveOriginal([original])
  await pending
  await nextTick()
  expect(screen.queryByRole('heading', { name: 'Alter Stand' })).not.toBeInTheDocument()
  expect(screen.getByRole('heading', { name: 'Neuer Stand' })).toBeInTheDocument()
})

it('meldet einen fehlgeschlagenen Abruf nach Rückkehr zur Rezeptliste', async () => {
  const user = userEvent.setup()
  vi.mocked(api.recipes).mockResolvedValueOnce([]).mockResolvedValueOnce([]).mockRejectedValueOnce(new Error('offline'))
  vi.mocked(api.plans).mockResolvedValue([])
  render(App)
  await screen.findByRole('heading', { name: 'Noch keine Rezepte' })
  await user.click(screen.getByRole('button', { name: 'Wochenplanung' }))
  await user.click(screen.getByRole('button', { name: 'Rezepte' }))
  expect(await screen.findByRole('alert')).toHaveTextContent('Rezepte konnten nicht geladen werden')
})

