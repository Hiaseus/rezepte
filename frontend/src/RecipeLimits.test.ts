import { fireEvent, render, screen, waitFor } from '@testing-library/vue'
import { describe, expect, it, vi } from 'vitest'
import RecipeWizard from './RecipeWizard.vue'
import { api, RequestError } from './api'
import type { ImportDraft, Recipe } from './types'

vi.mock('./api', async () => {
  const actual = await vi.importActual<typeof import('./api')>('./api')
  return { ...actual, api: { previewImport: vi.fn(), createRecipe: vi.fn(), updateRecipe: vi.fn() } }
})

const ingredient = { name: 'Linsen', amount: '1', unit: 'g' }
const recipe: Recipe = {
  id: 'r1', version: 1, name: 'Suppe', portions: '2',
  instructions: 'Kochen', sourceUrl: '', sourceNote: '', ingredients: [ingredient],
}
const next = () => fireEvent.click(screen.getByRole('button', { name: 'Weiter' }))

describe('Rezept-Eingabegrenzen', () => {
  it('akzeptiert die Text- und Dezimalgrenzen und sendet Kommazahlen als Dezimalstrings', async () => {
    const maxRecipe: Recipe = {
      ...recipe, name: '😀'.repeat(127) + 'x', portions: '123456789012,123456789012',
      instructions: 'Z'.repeat(20000), sourceUrl: 'https://x.test/' + 'a'.repeat(2033),
      sourceNote: 'Q'.repeat(5000),
      ingredients: [{ name: 'N'.repeat(255), amount: '000000000001,000000000001', unit: 'g'.repeat(40) }],
    }
    vi.mocked(api.updateRecipe).mockResolvedValueOnce(recipe)
    render(RecipeWizard, { props: { recipe: maxRecipe } })
    await next()
    await next()
    await next()
    await fireEvent.click(screen.getByRole('button', { name: 'Änderungen speichern' }))
    await waitFor(() => expect(api.updateRecipe).toHaveBeenCalledOnce())
    expect(api.updateRecipe).toHaveBeenCalledWith('r1', expect.objectContaining({
      name: maxRecipe.name, portions: '123456789012.123456789012',
      instructions: maxRecipe.instructions, sourceUrl: maxRecipe.sourceUrl, sourceNote: maxRecipe.sourceNote,
      ingredients: [{ ...maxRecipe.ingredients[0], amount: '000000000001.000000000001' }],
    }))
  })

  it('trimmt andere Textfelder, erhält aber Einheiten einschließlich Leerzeichen', async () => {
    const padded: Recipe = {
      ...recipe,
      name: ` ${'N'.repeat(255)} `,
      instructions: ` ${'Z'.repeat(20000)} `,
      sourceNote: ` ${'Q'.repeat(5000)} `,
      ingredients: [{ name: ` ${'I'.repeat(255)} `, amount: '1', unit: ` ${'g'.repeat(38)} ` }],
    }
    vi.mocked(api.updateRecipe).mockResolvedValueOnce(recipe)
    render(RecipeWizard, { props: { recipe: padded } })
    expect(screen.getByLabelText('Rezeptname')).toHaveValue(padded.name)
    await next()
    expect(screen.getByLabelText('Zutat 1 Name')).toHaveValue(padded.ingredients[0].name)
    expect(screen.getByLabelText('Zutat 1 Einheit')).toHaveValue(padded.ingredients[0].unit)
    await next()
    expect(screen.getByLabelText('Zubereitung')).toHaveValue(padded.instructions)
    expect(screen.getByLabelText('Quellen-/Lizenzhinweis (optional)')).toHaveValue(padded.sourceNote)
    await next()
    await fireEvent.click(screen.getByRole('button', { name: 'Änderungen speichern' }))
    await waitFor(() => expect(api.updateRecipe).toHaveBeenCalledOnce())
    expect(api.updateRecipe).toHaveBeenCalledWith('r1', expect.objectContaining({
      name: padded.name.trim(), instructions: padded.instructions.trim(), sourceNote: padded.sourceNote.trim(),
      ingredients: [{ name: padded.ingredients[0].name.trim(), amount: '1', unit: padded.ingredients[0].unit }],
    }))
  })

  it.each([
    [' ' + 'g'.repeat(40), /40 Zeichen/],
    ['   ', /Einheit angeben/],
  ])('prüft die unveränderte Einheit %s', async (unit, message) => {
    render(RecipeWizard, { props: { recipe: { ...recipe, ingredients: [{ ...ingredient, unit }] } } })
    await next()
    await next()
    expect(screen.getByLabelText('Zutat 1 Einheit')).toHaveValue(unit)
    expect(screen.getByLabelText('Zutat 1 Einheit')).toHaveAccessibleDescription(message)
    expect(api.updateRecipe).not.toHaveBeenCalled()
  })

  it('benennt überlange Grunddaten am Feld und erhält sie zur Korrektur', async () => {
    const name = '😀'.repeat(128)
    const portions = '1234567890123'
    render(RecipeWizard, { props: { recipe: { ...recipe, name, portions } } })
    await next()
    expect(screen.getByLabelText('Rezeptname')).toHaveValue(name)
    expect(screen.getByLabelText('Rezeptname')).toHaveAccessibleDescription(/255 Zeichen/)
    expect(screen.getByLabelText('Rezeptportionen')).toHaveValue(portions)
    expect(screen.getByLabelText('Rezeptportionen')).toHaveAccessibleDescription(/12 Vor- und 12 Nachkommastellen/)
    expect(api.updateRecipe).not.toHaveBeenCalled()
  })

  it('benennt überlange Zutatenwerte am jeweiligen Feld und erhält sie', async () => {
    const invalid = { name: 'N'.repeat(256), amount: '0,1234567890123', unit: 'g'.repeat(41) }
    render(RecipeWizard, { props: { recipe: { ...recipe, ingredients: [invalid] } } })
    await next()
    await next()
    for (const [label, value, message] of [
      ['Zutat 1 Name', invalid.name, /255 Zeichen/],
      ['Zutat 1 Menge', invalid.amount, /12 Vor- und 12 Nachkommastellen/],
      ['Zutat 1 Einheit', invalid.unit, /40 Zeichen/],
    ] as const) {
      expect(screen.getByLabelText(label)).toHaveValue(value)
      expect(screen.getByLabelText(label)).toHaveAccessibleDescription(message)
    }
    expect(api.updateRecipe).not.toHaveBeenCalled()
  })

  it.each(['0', '0,000', '-1', '1,', '1.2.3', '1e2'])('lehnt ungültige oder nicht positive Dezimalwerte ab: %s', async (value) => {
    render(RecipeWizard, { props: { recipe: { ...recipe, portions: value } } })
    await next()
    expect(screen.getByLabelText('Rezeptportionen')).toHaveAccessibleDescription(/positive Zahl/)
    expect(api.updateRecipe).not.toHaveBeenCalled()
  })

  it.each(['1234567890123', '0,1234567890123'])('lehnt zu viele Dezimalstellen bei Menge und Portionen ab: %s', async (value) => {
    render(RecipeWizard, { props: { recipe: { ...recipe, portions: value, ingredients: [{ ...ingredient, amount: value }] } } })
    await next()
    expect(screen.getByLabelText('Rezeptportionen')).toHaveAccessibleDescription(/12 Vor- und 12 Nachkommastellen/)
    await fireEvent.update(screen.getByLabelText('Rezeptportionen'), '1')
    await next()
    await next()
    expect(screen.getByLabelText('Zutat 1 Menge')).toHaveAccessibleDescription(/12 Vor- und 12 Nachkommastellen/)
  })

  it('erkennt auch serverseitig leere Steuerzeichen als fehlenden Namen', async () => {
    render(RecipeWizard, { props: { recipe: { ...recipe, name: '\u001c\u001d' } } })
    await next()
    expect(screen.getByLabelText('Rezeptname')).toHaveAccessibleDescription('Bitte einen Rezeptnamen angeben.')
  })

  it('benennt überlange Zubereitung und Quellenfelder und erhält die Eingaben', async () => {
    const invalid: Recipe = {
      ...recipe, instructions: 'Z'.repeat(20001),
      sourceUrl: 'https://x.test/' + 'a'.repeat(2034), sourceNote: 'Q'.repeat(5001),
    }
    render(RecipeWizard, { props: { recipe: invalid } })
    await next()
    await next()
    await next()
    for (const [label, value, message] of [
      ['Zubereitung', invalid.instructions, /20000 Zeichen/],
      ['Quell-Link (optional)', invalid.sourceUrl, /2048 Zeichen/],
      ['Quellen-/Lizenzhinweis (optional)', invalid.sourceNote, /5000 Zeichen/],
    ] as const) {
      expect(screen.getByLabelText(label)).toHaveValue(value)
      expect(screen.getByLabelText(label)).toHaveAccessibleDescription(message)
    }
    expect(api.updateRecipe).not.toHaveBeenCalled()
  })

  it('erhält 201 importierte Zutaten und ermöglicht Korrektur auf 200', async () => {
    const draft: ImportDraft = {
      name: 'Import', portions: '2', instructions: 'Kochen', sourceUrl: 'https://example.test/a',
      sourceNote: '', ingredients: Array.from({ length: 201 }, (_, i) => ({ ...ingredient, name: `Zutat ${i + 1}`, raw: '' })),
      warnings: [],
    }
    vi.mocked(api.previewImport).mockResolvedValueOnce(draft)
    const { container } = render(RecipeWizard)
    await fireEvent.click(screen.getByRole('button', { name: 'Rezept-Link als Entwurf importieren' }))
    await fireEvent.update(screen.getByLabelText('Öffentlicher Rezept-Link'), draft.sourceUrl)
    await fireEvent.click(screen.getByLabelText(/Ich habe Nutzungsbedingungen/))
    await fireEvent.click(screen.getByRole('button', { name: 'Vorschau abrufen' }))
    await screen.findByLabelText('Rezeptname')
    await next()
    expect(container.querySelector('#ingredient-200-name')).toHaveValue('Zutat 201')
    await fireEvent.submit(container.querySelector('form.wizard-form')!)
    expect(screen.getByRole('alert')).toHaveTextContent('Höchstens 200 Zutaten')
    expect(api.createRecipe).not.toHaveBeenCalled()
    await fireEvent.click(container.querySelectorAll('button.danger-text')[200])
    expect(container.querySelector('form.wizard-form button.button-secondary')).toBeDisabled()
    await fireEvent.submit(container.querySelector('form.wizard-form')!)
    expect(screen.getByLabelText('Zubereitung')).toHaveValue('Kochen')
  })

  it('zeigt einen Serverfehler zur Quelle im richtigen Schritt am Feld', async () => {
    vi.mocked(api.updateRecipe).mockRejectedValueOnce(
      new RequestError(400, { message: 'Quelle prüfen', fields: { sourceNote: 'Hinweis prüfen' } }),
    )
    render(RecipeWizard, { props: { recipe } })
    await next()
    await next()
    await next()
    await fireEvent.click(screen.getByRole('button', { name: 'Änderungen speichern' }))
    expect(await screen.findByLabelText('Quellen-/Lizenzhinweis (optional)')).toHaveAccessibleDescription('Hinweis prüfen')
  })
})
