import { fireEvent, render, screen, waitFor, within } from '@testing-library/vue'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import RecipeWizard from './RecipeWizard.vue'
import { api, RequestError } from './api'
import type { ImportDraft, Recipe } from './types'

vi.mock('./api', async () => {
  const actual = await vi.importActual<typeof import('./api')>('./api')
  return {
    ...actual,
    api: {
      previewImport: vi.fn(),
      createRecipe: vi.fn(),
      updateRecipe: vi.fn(),
    },
  }
})

const recipe: Recipe = {
  id: 'r1',
  version: 3,
  name: 'Linsensuppe',
  portions: '4',
  instructions: 'Linsen garen.',
  sourceUrl: '',
  sourceNote: '',
  ingredients: [{ name: 'Linsen', amount: '250', unit: 'g' }],
}

describe('RecipeWizard', () => {
  it('zeigt Zeilen als Schritte und bewahrt den Zubereitungstext beim Bearbeiten', async () => {
    const user = userEvent.setup()
    const instructions = 'Vorbereiten.\n\nGaren.'
    vi.mocked(api.updateRecipe).mockResolvedValueOnce({ ...recipe, instructions })
    render(RecipeWizard, { props: { recipe: { ...recipe, instructions } } })
    await user.click(screen.getByRole('button', { name: 'Weiter' }))
    await user.click(screen.getByRole('button', { name: 'Weiter' }))
    expect(screen.getByLabelText('Zubereitung')).toHaveValue(instructions)
    await user.click(screen.getByRole('button', { name: 'Weiter' }))
    const steps = within(screen.getByRole('list', { name: 'Zubereitung' })).getAllByRole('listitem')
    expect(steps.map((step) => step.textContent)).toEqual(['Vorbereiten.', 'Garen.'])
    await user.click(screen.getByRole('button', { name: 'Änderungen speichern' }))
    expect(api.updateRecipe).toHaveBeenCalledWith(recipe.id, expect.objectContaining({ instructions }))
  })

  it('führt durch Erfassung, erlaubt Korrektur und behält Entwurf bei API-Fehler', async () => {
    const user = userEvent.setup()
    vi.mocked(api.createRecipe).mockRejectedValueOnce(
      new RequestError(400, { code: 'VALIDATION', message: 'Portionen ungültig', fields: { name: 'Name prüfen' } }),
    )
    render(RecipeWizard)

    await user.type(screen.getByLabelText('Rezeptname'), 'Gemüsepfanne')
    await user.type(screen.getByLabelText('Rezeptportionen'), '4')
    expect(screen.queryByRole('checkbox')).not.toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Weiter' }))

    await user.type(screen.getByLabelText('Zutat 1 Name'), 'Paprika')
    await user.type(screen.getByLabelText('Zutat 1 Menge'), '300')
    await user.type(screen.getByLabelText('Zutat 1 Einheit'), 'g')
    await user.click(screen.getByRole('button', { name: 'Weiter' }))
    await user.type(screen.getByLabelText('Zubereitung'), 'Paprika anbraten.')
    await user.click(screen.getByRole('button', { name: 'Weiter' }))

    expect(screen.getByText('Gemüsepfanne')).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Zurück' }))
    expect(screen.getByLabelText('Zubereitung')).toHaveValue('Paprika anbraten.')
    await user.click(screen.getByRole('button', { name: 'Weiter' }))
    await user.click(screen.getByRole('button', { name: 'Rezept speichern' }))

    await waitFor(() => expect(screen.getAllByRole('alert')[0]).toHaveTextContent('Portionen ungültig'))
    expect(screen.getByLabelText('Rezeptname')).toHaveValue('Gemüsepfanne')
    expect(api.createRecipe).toHaveBeenCalledWith(expect.objectContaining({
      name: 'Gemüsepfanne',
      portions: '4',
      ingredients: [{ name: 'Paprika', amount: '300', unit: 'g' }],
    }))
    expect(vi.mocked(api.createRecipe).mock.calls[0][0]).not.toHaveProperty('vegetarian')
  })

  it('zeigt feldbezogene Fehler und speichert nicht bei unvollständigen Pflichtangaben', async () => {
    const user = userEvent.setup()
    render(RecipeWizard)
    await user.click(screen.getByRole('button', { name: 'Weiter' }))
    expect(screen.getByText('Bitte einen Rezeptnamen angeben.')).toBeInTheDocument()
    expect(screen.getByText('Portionen müssen eine positive Zahl sein.')).toBeInTheDocument()
    expect(api.createRecipe).not.toHaveBeenCalled()
  })

  it('importiert ohne Checkbox und zeigt Rohzutaten als editierbaren Entwurf', async () => {
    const user = userEvent.setup()
    const draft: ImportDraft = {
      name: 'Ofengemüse',
      portions: '',
      instructions: '',
      sourceUrl: 'https://example.test/recipe',
      sourceNote: '',
      ingredients: [{ name: '', amount: '', unit: '', raw: '2 große Möhren, grob geschnitten' }],
      warnings: ['Portionen fehlen.'],
    }
    vi.mocked(api.previewImport).mockResolvedValueOnce(draft)
    render(RecipeWizard)

    await user.click(screen.getByRole('button', { name: 'Rezept-Link als Entwurf importieren' }))
    await user.type(screen.getByLabelText('Öffentlicher Rezept-Link'), 'https://example.test/recipe')
    expect(screen.queryByRole('checkbox')).not.toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Rezeptseite in neuem Tab öffnen' })).not.toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Vorschau abrufen' }))
    expect(await screen.findByText('Portionen fehlen.')).toBeInTheDocument()
    await user.type(screen.getByLabelText('Rezeptportionen'), '2')
    await user.click(screen.getByRole('button', { name: 'Weiter' }))
    await user.click(screen.getByText('Importierte Rohangabe prüfen'))
    expect(screen.getByText('2 große Möhren, grob geschnitten')).toBeInTheDocument()
    expect(screen.getByLabelText('Zutat 1 Menge')).toHaveValue('')
    await user.click(screen.getByRole('button', { name: 'Zurück' }))
    expect(screen.queryByRole('checkbox')).not.toBeInTheDocument()
    expect(api.previewImport).toHaveBeenCalledWith('https://example.test/recipe')
    expect(api.createRecipe).not.toHaveBeenCalled()
  })

  it('verwirft eine veraltete Importantwort und erhält den vorhandenen Entwurf', async () => {
    let resolveImport!: (draft: ImportDraft) => void
    vi.mocked(api.previewImport).mockReturnValueOnce(new Promise((resolve) => { resolveImport = resolve }))
    render(RecipeWizard)
    await fireEvent.update(screen.getByLabelText('Rezeptname'), 'Mein Entwurf')
    await fireEvent.update(screen.getByLabelText('Rezeptportionen'), '3')
    await fireEvent.click(screen.getByRole('button', { name: 'Rezept-Link als Entwurf importieren' }))
    const url = screen.getByLabelText('Öffentlicher Rezept-Link')
    await fireEvent.update(url, 'https://example.test/first')
    await fireEvent.click(screen.getByRole('button', { name: 'Vorschau abrufen' }))
    await fireEvent.update(url, 'https://example.test/other')
    await fireEvent.update(url, 'https://example.test/first')
    resolveImport({
      name: 'Veraltete Vorschau', portions: '2', instructions: 'Kochen',
      sourceUrl: 'https://example.test/first', sourceNote: '',
      ingredients: [], warnings: [],
    })
    expect(await screen.findByRole('alert')).toHaveTextContent('Vorschau wurde verworfen')
    await fireEvent.click(screen.getByRole('button', { name: 'Import schließen' }))
    expect(screen.getByLabelText('Rezeptname')).toHaveValue('Mein Entwurf')
    expect(screen.getByLabelText('Rezeptportionen')).toHaveValue('3')
  })

  it('ignoriert einen alten Abruffehler nach Schließen und erneutem Start', async () => {
    let rejectOld!: (error: Error) => void
    let resolveNew!: (draft: ImportDraft) => void
    vi.mocked(api.previewImport)
      .mockReturnValueOnce(new Promise((_, reject) => { rejectOld = reject }))
      .mockReturnValueOnce(new Promise((resolve) => { resolveNew = resolve }))
    render(RecipeWizard)
    await fireEvent.click(screen.getByRole('button', { name: 'Rezept-Link als Entwurf importieren' }))
    await fireEvent.update(screen.getByLabelText('Öffentlicher Rezept-Link'), 'https://example.test/recipe')
    await fireEvent.click(screen.getByRole('button', { name: 'Vorschau abrufen' }))
    await fireEvent.click(screen.getByRole('button', { name: 'Import schließen' }))
    await fireEvent.click(screen.getByRole('button', { name: 'Rezept-Link als Entwurf importieren' }))
    await fireEvent.click(screen.getByRole('button', { name: 'Vorschau abrufen' }))
    rejectOld(new Error('Veralteter Fehler'))
    await waitFor(() => expect(screen.getByRole('button', { name: 'Import wird geprüft…' })).toBeDisabled())
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
    resolveNew({
      name: 'Neue Vorschau', portions: '2', instructions: 'Kochen',
      sourceUrl: 'https://example.test/recipe', sourceNote: '', ingredients: [], warnings: [],
    })
    expect(await screen.findByLabelText('Rezeptname')).toHaveValue('Neue Vorschau')
  })

  it('lädt ein vorhandenes Rezept in den editierbaren Assistenten', () => {
    render(RecipeWizard, { props: { recipe } })
    expect(screen.getByLabelText('Rezeptname')).toHaveValue('Linsensuppe')
    expect(screen.getByLabelText('Rezeptportionen')).toHaveValue('4')
    // Der geführte Ablauf stellt die Zutatenkorrektur im zweiten Schritt bereit.
  })

  it('erhält Rezeptänderungen bei Versionskonflikt ohne Vegetarisch-Feld', async () => {
    vi.mocked(api.updateRecipe).mockRejectedValueOnce(new RequestError(409, { message: 'Version veraltet' }))
    render(RecipeWizard, { props: { recipe } })
    await fireEvent.update(screen.getByLabelText('Rezeptname'), 'Mein Entwurf')
    for (let step = 0; step < 3; step++) {
      await fireEvent.click(screen.getByRole('button', { name: 'Weiter' }))
    }
    await fireEvent.click(screen.getByRole('button', { name: 'Änderungen speichern' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Version veraltet')
    expect(screen.getByRole('heading', { name: 'Mein Entwurf' })).toBeInTheDocument()
    const sent = vi.mocked(api.updateRecipe).mock.calls[0][1]
    expect(sent.version).toBe(3)
    expect(sent).not.toHaveProperty('vegetarian')
    await fireEvent.click(screen.getByRole('button', { name: /Grunddaten/ }))
    expect(screen.getByLabelText('Rezeptname')).toHaveValue('Mein Entwurf')
  })

  it('zeigt vorhandene Rezeptzutaten im Schritt Zutaten zur Bearbeitung an', async () => {
    const user = userEvent.setup()
    render(RecipeWizard, { props: { recipe } })
    await user.click(screen.getByRole('button', { name: 'Weiter' }))
    expect(screen.getByLabelText('Zutat 1 Menge')).toHaveValue('250')
  })

  it.each(['javascript:alert(1)', '  JaVaScRiPt:alert(1)', 'data:text/html,test', '/relativer-pfad'])('zeigt die unsichere Quelle %s nur als Text', async (sourceUrl) => {
    const user = userEvent.setup()
    render(RecipeWizard, { props: { recipe: { ...recipe, sourceUrl } } })
    for (let step = 0; step < 3; step++) {
      await user.click(screen.getByRole('button', { name: 'Weiter' }))
    }
    expect(screen.getByText(sourceUrl.trim())).toBeInTheDocument()
    expect(screen.queryByRole('link')).not.toBeInTheDocument()
  })

  it.each(['http://example.test/recipe', 'https://example.test/recipe'])('verlinkt die HTTP(S)-Quelle %s', async (sourceUrl) => {
    const user = userEvent.setup()
    render(RecipeWizard, { props: { recipe: { ...recipe, sourceUrl } } })
    for (let step = 0; step < 3; step++) {
      await user.click(screen.getByRole('button', { name: 'Weiter' }))
    }
    expect(screen.getByRole('link', { name: sourceUrl })).toHaveAttribute('href', sourceUrl)
    expect(screen.getByRole('link', { name: sourceUrl })).toHaveAttribute('rel', 'noopener noreferrer')
  })
})
