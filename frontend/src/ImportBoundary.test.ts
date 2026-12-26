import { fireEvent, render, screen } from '@testing-library/vue'
import { nextTick } from 'vue'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import RecipeWizard from './RecipeWizard.vue'
import { api, RequestError } from './api'

vi.mock('./api', async () => {
  const actual = await vi.importActual<typeof import('./api')>('./api')
  return { ...actual, api: { previewImport: vi.fn(), createRecipe: vi.fn(), updateRecipe: vi.fn() } }
})

beforeEach(() => vi.clearAllMocks())

describe('Import: Fehlerfälle', () => {
  it('erhält bei Abruffehler die URL und täuscht keinen Import vor', async () => {
    vi.mocked(api.previewImport).mockRejectedValueOnce(
      new RequestError(400, { code: 'NETWORK', message: 'Abruf nicht möglich' }),
    )
    render(RecipeWizard)
    await fireEvent.click(screen.getByRole('button', { name: 'Rezept-Link als Entwurf importieren' }))
    const url = screen.getByLabelText('Öffentlicher Rezept-Link')
    await fireEvent.update(url, 'https://example.test/recipe')
    await fireEvent.click(screen.getByRole('button', { name: 'Vorschau abrufen' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Abruf nicht möglich')
    expect(url).toHaveValue('https://example.test/recipe')
    expect(api.createRecipe).not.toHaveBeenCalled()
  })

  it('überschreibt nach Schließen des Imports keine inzwischen manuell bearbeiteten Eingaben', async () => {
    let resolveImport!: (draft: Awaited<ReturnType<typeof api.previewImport>>) => void
    vi.mocked(api.previewImport).mockReturnValueOnce(new Promise((resolve) => { resolveImport = resolve }))
    render(RecipeWizard)
    await fireEvent.click(screen.getByRole('button', { name: 'Rezept-Link als Entwurf importieren' }))
    await fireEvent.update(screen.getByLabelText('Öffentlicher Rezept-Link'), 'https://example.test/recipe')
    await fireEvent.click(screen.getByRole('button', { name: 'Vorschau abrufen' }))
    await fireEvent.click(screen.getByRole('button', { name: 'Import schließen' }))
    await fireEvent.update(screen.getByLabelText('Rezeptname'), 'Manueller Entwurf')
    resolveImport({
      name: 'Verspäteter Import', portions: '2', instructions: 'Kochen',
      sourceUrl: 'https://example.test/recipe', sourceNote: '', ingredients: [], warnings: [],
    })
    await Promise.resolve()
    await nextTick()
    expect(screen.getByLabelText('Rezeptname')).toHaveValue('Manueller Entwurf')
  })
})
