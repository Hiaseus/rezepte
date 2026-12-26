import { fireEvent, render, screen, waitFor } from '@testing-library/vue'
import { expect, it, vi } from 'vitest'
import RecipeWizard from './RecipeWizard.vue'
import { api } from './api'
import type { Recipe } from './types'

vi.mock('./api', async () => {
  const actual = await vi.importActual<typeof import('./api')>('./api')
  return { ...actual, api: { updateRecipe: vi.fn(), createRecipe: vi.fn(), previewImport: vi.fn() } }
})

it('erhält eine bestehende abweichende Einheit bei einer anderen Rezeptänderung', async () => {
  const recipe: Recipe = {
    id: 'legacy', version: 1, name: 'Alt', portions: '1', instructions: 'Kochen',
    sourceUrl: '', sourceNote: '',
    ingredients: [{ name: 'Salz', amount: '0.499', unit: ' g' }],
  }
  vi.mocked(api.updateRecipe).mockResolvedValue(recipe)
  render(RecipeWizard, { props: { recipe } })
  await fireEvent.update(screen.getByLabelText('Rezeptname'), 'Neu')
  await fireEvent.click(screen.getByRole('button', { name: 'Weiter' }))
  expect(screen.getByLabelText('Zutat 1 Einheit')).toHaveValue(' g')
  await fireEvent.click(screen.getByRole('button', { name: 'Weiter' }))
  await fireEvent.click(screen.getByRole('button', { name: 'Weiter' }))
  await fireEvent.click(screen.getByRole('button', { name: 'Änderungen speichern' }))
  await waitFor(() => expect(api.updateRecipe).toHaveBeenCalled())
  expect(vi.mocked(api.updateRecipe).mock.calls[0][1].ingredients[0].unit).toBe(' g')
})

it('sendet bei einem neuen Rezept die eingegebene Einheit einschließlich Leerzeichen', async () => {
  const recipe: Recipe = {
    id: 'new', version: 0, name: 'Neu', portions: '1', instructions: 'Kochen',
    sourceUrl: '', sourceNote: '', ingredients: [{ name: 'Salz', amount: '1', unit: ' g ' }],
  }
  vi.mocked(api.createRecipe).mockResolvedValue(recipe)
  render(RecipeWizard)
  await fireEvent.update(screen.getByLabelText('Rezeptname'), recipe.name)
  await fireEvent.update(screen.getByLabelText('Rezeptportionen'), recipe.portions)
  await fireEvent.click(screen.getByRole('button', { name: 'Weiter' }))
  await fireEvent.update(screen.getByLabelText('Zutat 1 Name'), 'Salz')
  await fireEvent.update(screen.getByLabelText('Zutat 1 Menge'), '1')
  await fireEvent.update(screen.getByLabelText('Zutat 1 Einheit'), ' g ')
  await fireEvent.click(screen.getByRole('button', { name: 'Weiter' }))
  await fireEvent.update(screen.getByLabelText('Zubereitung'), 'Kochen')
  await fireEvent.click(screen.getByRole('button', { name: 'Weiter' }))
  await fireEvent.click(screen.getByRole('button', { name: 'Rezept speichern' }))
  await waitFor(() => expect(api.createRecipe).toHaveBeenCalled())
  expect(vi.mocked(api.createRecipe).mock.calls[0][0].ingredients[0].unit).toBe(' g ')
})

it.each(['g', 'G', 'g ', '\u00a0g\u00a0', ' ' + 'g'.repeat(39)])(
  'bewahrt die exakte Einheit %j beim Bearbeiten',
  async (unit) => {
    const recipe: Recipe = {
      id: 'legacy', version: 1, name: 'Alt', portions: '1', instructions: 'Kochen',
      sourceUrl: '', sourceNote: '', ingredients: [{ name: 'Salz', amount: '0.5', unit }],
    }
    vi.mocked(api.updateRecipe).mockResolvedValue(recipe)
    render(RecipeWizard, { props: { recipe } })
    for (let i = 0; i < 3; i++) await fireEvent.click(screen.getByRole('button', { name: 'Weiter' }))
    await fireEvent.click(screen.getByRole('button', { name: 'Änderungen speichern' }))
    await waitFor(() => expect(api.updateRecipe).toHaveBeenCalledOnce())
    expect(vi.mocked(api.updateRecipe).mock.calls[0][1].ingredients[0].unit).toBe(unit)
  },
)
