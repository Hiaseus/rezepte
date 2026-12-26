import { fireEvent, render, screen, waitFor, within } from '@testing-library/vue'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import PlannerView from './PlannerView.vue'
import { api, RequestError } from './api'
import type { PlanSummary, Recipe, WeekPlan } from './types'

vi.mock('./api', async () => {
  const actual = await vi.importActual<typeof import('./api')>('./api')
  return {
    ...actual,
    api: {
      recipes: vi.fn(),
      plans: vi.fn(),
      plan: vi.fn(),
      createPlan: vi.fn(),
      updatePlan: vi.fn(),
    },
  }
})

const recipes: Recipe[] = [
  { id: 'r1', version: 0, name: 'Linsensuppe', portions: '4', instructions: 'Linsen garen.', sourceUrl: '', sourceNote: '', ingredients: [{ name: 'Tomaten', amount: '400', unit: 'g' }] },
  { id: 'r2', version: 0, name: 'Gemüsepfanne', portions: '2', instructions: 'Garen.', sourceUrl: '', sourceNote: '', ingredients: [{ name: 'Gemüse', amount: '1', unit: 'Stück' }] },
]
const summaries: PlanSummary[] = [{ id: 'p1', version: 2, startDate: '2026-12-28' }]
const plan: WeekPlan = {
  id: 'p1',
  version: 2,
  startDate: '2026-12-28',
  days: Array.from({ length: 7 }, (_, offset) => ({
    offset,
    date: new Date(Date.UTC(2026, 11, 28 + offset)).toISOString().slice(0, 10),
    recipeId: 'r1',
    personCount: offset === 1 ? 2 : 3,
    recipeName: 'Linsensuppe',
    instructions: 'Linsen garen.',
    ingredients: [{ name: 'Tomaten', amount: offset === 1 ? '< 1' : '300', unit: 'g' }],
  })),
  shoppingList: [{ name: 'Tomaten', amount: '2100', unit: 'g' }],
}

beforeEach(() => {
  vi.mocked(api.recipes).mockResolvedValue(recipes)
  vi.mocked(api.plans).mockResolvedValue([])
  vi.mocked(api.plan).mockResolvedValue(plan)
})

describe('PlannerView', () => {
  it('plant alle Rezepte auch mit altem false-Feld und sendet sieben Personenzahlen als Zahlen', async () => {
    const user = userEvent.setup()
    vi.mocked(api.recipes).mockResolvedValue(recipes.map((recipe) => ({ ...recipe, vegetarian: false })))
    vi.mocked(api.createPlan).mockResolvedValue(plan)
    render(PlannerView)
    await screen.findByLabelText('Tag 1')
    await user.type(screen.getByLabelText('Startdatum'), '2026-12-28')
    for (const day of ['Montag · 28.12.2026', 'Dienstag · 29.12.2026', 'Mittwoch · 30.12.2026', 'Donnerstag · 31.12.2026', 'Freitag · 01.01.2027', 'Samstag · 02.01.2027', 'Sonntag · 03.01.2027']) {
      await user.selectOptions(screen.getByLabelText(day), 'r1')
    }
    expect(screen.getAllByRole('option', { name: 'Gemüsepfanne' })).toHaveLength(7)
    await user.selectOptions(screen.getByLabelText('Sonntag · 03.01.2027'), 'r2')
    await fireEvent.update(screen.getByLabelText('Personenzahl · Montag · 28.12.2026'), '1')
    await fireEvent.update(screen.getByLabelText('Personenzahl · Dienstag · 29.12.2026'), '2147483647')
    await user.click(screen.getByRole('button', { name: 'Wochenplan speichern' }))
    await waitFor(() => expect(api.createPlan).toHaveBeenCalled())
    const sent = vi.mocked(api.createPlan).mock.calls[0][0]
    expect(sent.startDate).toBe('2026-12-28')
    expect(sent.entries).toHaveLength(7)
    expect(sent.entries.map((entry) => entry.offset)).toEqual([0, 1, 2, 3, 4, 5, 6])
    expect(sent.entries.map((entry) => entry.recipeId)).toEqual(['r1', 'r1', 'r1', 'r1', 'r1', 'r1', 'r2'])
    expect(sent.entries.map((entry) => entry.personCount)).toEqual([1, 2147483647, 3, 3, 3, 3, 3])
    expect(typeof sent.entries[0].personCount).toBe('number')
    expect(screen.getByRole('status')).toHaveTextContent('wurde gespeichert')
  })

  it('öffnet einen gespeicherten Plan mit den aktuellen Tages- und Einkaufsdaten', async () => {
    const user = userEvent.setup()
    vi.mocked(api.plans).mockResolvedValue(summaries)
    vi.mocked(api.plan).mockResolvedValueOnce({
      ...plan,
      days: plan.days.map((day) => ({ ...day, instructions: 'Vorbereiten.\n\nGaren.' })),
    })
    render(PlannerView)
    await user.click(await screen.findByRole('button', { name: /Woche ab/ }))
    expect(await screen.findByRole('heading', { name: 'Einkaufsliste' })).toBeInTheDocument()
    expect(screen.getAllByRole('heading', { name: 'Linsensuppe' })).toHaveLength(7)
    expect(screen.getByText('Tomaten', { selector: 'span' })).toBeInTheDocument()
    expect(screen.getByText('2100 g')).toBeInTheDocument()
    expect(screen.getByText(/Andere Einheiten werden auf maximal drei Nachkommastellen/)).toBeInTheDocument()
    expect(screen.getByText('Tomaten — < 1 g')).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Zutaten für 2 Personen' })).toBeInTheDocument()
    const steps = within(screen.getAllByRole('list', { name: 'Zubereitung' })[0]).getAllByRole('listitem')
    expect(steps.map((step) => step.textContent)).toEqual(['Vorbereiten.', 'Garen.'])
    expect(api.plan).toHaveBeenCalledWith('p1')
  })

  it('zeigt Validierungs- und Ladefehler statt einen Planerfolg vorzutäuschen', async () => {
    const user = userEvent.setup()
    render(PlannerView)
    await screen.findByLabelText('Tag 1')
    await user.click(screen.getByRole('button', { name: 'Wochenplan speichern' }))
    expect(screen.getByRole('alert')).toHaveTextContent('unvollständig')
    expect(screen.getByText('Bitte ein gültiges Startdatum auswählen.')).toBeInTheDocument()
    expect(api.createPlan).not.toHaveBeenCalled()
  })

  it('behält eine Auswahl bei Konflikt oder API-Fehler zur Korrektur', async () => {
    const user = userEvent.setup()
    vi.mocked(api.createPlan).mockRejectedValueOnce(
      new RequestError(409, { code: 'CONFLICT', message: 'Planversion veraltet' }),
    )
    render(PlannerView)
    await screen.findByLabelText('Tag 1')
    await user.type(screen.getByLabelText('Startdatum'), '2026-12-28')
    await user.selectOptions(screen.getByLabelText('Montag · 28.12.2026'), 'r1')
    for (const day of ['Dienstag · 29.12.2026', 'Mittwoch · 30.12.2026', 'Donnerstag · 31.12.2026', 'Freitag · 01.01.2027', 'Samstag · 02.01.2027', 'Sonntag · 03.01.2027']) {
      await user.selectOptions(screen.getByLabelText(day), 'r1')
    }
    await user.click(screen.getByRole('button', { name: 'Wochenplan speichern' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Planversion veraltet')
    expect(screen.getByLabelText('Montag · 28.12.2026')).toHaveValue('r1')
  })

  it('benennt beim Bearbeiten eines Plans einen fehlenden Tag direkt am Feld', async () => {
    const user = userEvent.setup()
    vi.mocked(api.plans).mockResolvedValue(summaries)
    render(PlannerView)
    await user.click(await screen.findByRole('button', { name: /Woche ab/ }))
    await user.click(screen.getByText('Plan bearbeiten'))
    await user.selectOptions(screen.getByLabelText('Montag · 28.12.2026'), '')
    await user.selectOptions(screen.getByLabelText('Dienstag · 29.12.2026'), '')
    await user.click(screen.getByRole('button', { name: 'Änderungen speichern' }))
    expect(api.updatePlan).not.toHaveBeenCalled()
    const day = screen.getByLabelText('Montag · 28.12.2026')
    expect(day).toHaveAttribute('aria-invalid', 'true')
    expect(day).toHaveAccessibleDescription('Bitte für diesen Tag ein Rezept auswählen.')
    await user.selectOptions(day, 'r1')
    expect(day).toHaveAttribute('aria-invalid', 'false')
    expect(screen.getByLabelText('Dienstag · 29.12.2026')).toHaveAccessibleDescription('Bitte für diesen Tag ein Rezept auswählen.')
  })

  it('ordnet Serverfehler beim Bearbeiten dem betroffenen Tag zu und erhält die Auswahl', async () => {
    const user = userEvent.setup()
    vi.mocked(api.plans).mockResolvedValue(summaries)
    vi.mocked(api.updatePlan).mockRejectedValueOnce(
      new RequestError(400, { message: 'Zuordnung prüfen', fields: { 'entries[1].recipeId': 'Rezept nicht verfügbar' } }),
    )
    render(PlannerView)
    await user.click(await screen.findByRole('button', { name: /Woche ab/ }))
    await user.click(screen.getByText('Plan bearbeiten'))
    await user.click(screen.getByRole('button', { name: 'Änderungen speichern' }))
    const day = screen.getByLabelText('Dienstag · 29.12.2026')
    expect(day).toHaveAccessibleDescription('Rezept nicht verfügbar')
    expect(day).toHaveValue('r1')
    expect(screen.getByRole('alert')).toHaveTextContent('Zuordnung prüfen')
  })

  it('verknüpft den Datumsfehler beim Bearbeiten mit dem Eingabefeld', async () => {
    const user = userEvent.setup()
    vi.mocked(api.plans).mockResolvedValue(summaries)
    render(PlannerView)
    await user.click(await screen.findByRole('button', { name: /Woche ab/ }))
    await user.click(screen.getByText('Plan bearbeiten'))
    await user.clear(screen.getByLabelText('Startdatum'))
    await user.click(screen.getByRole('button', { name: 'Änderungen speichern' }))
    expect(screen.getByLabelText('Startdatum')).toHaveAccessibleDescription('Bitte ein gültiges Startdatum auswählen.')
    expect(api.updatePlan).not.toHaveBeenCalled()
  })

  it('lehnt ein überlaufendes Startdatum auch beim Bearbeiten lokal ab und erhält den Entwurf', async () => {
    vi.mocked(api.plans).mockResolvedValue(summaries)
    render(PlannerView)
    await fireEvent.click(await screen.findByRole('button', { name: /Woche ab/ }))
    await fireEvent.click(screen.getByText('Plan bearbeiten'))
    await fireEvent.update(screen.getByLabelText('Personenzahl · Dienstag · 29.12.2026'), '9')
    await fireEvent.update(screen.getByLabelText('Startdatum'), '9999-12-31')
    expect(screen.getByLabelText('Personenzahl · Tag 2')).toHaveValue('9')
    expect(screen.getByLabelText('Startdatum')).toHaveAttribute('aria-invalid', 'true')
    await fireEvent.click(screen.getByRole('button', { name: 'Änderungen speichern' }))
    expect(api.updatePlan).not.toHaveBeenCalled()
    expect(screen.getByLabelText('Personenzahl · Tag 2')).toHaveValue('9')
  })

  it('validiert mehrere Personenzahlen unabhängig und erhält ihre Texte', async () => {
    render(PlannerView)
    await screen.findByLabelText('Tag 1')
    const invalid = ['', '0', '-1', '3.0', '3,5', '2147483648', '1e2']
    for (let index = 0; index < 7; index++) {
      await fireEvent.update(screen.getByLabelText(`Personenzahl · Tag ${index + 1}`), invalid[index])
    }
    await fireEvent.click(screen.getByRole('button', { name: 'Wochenplan speichern' }))
    for (let index = 0; index < 7; index++) {
      const field = screen.getByLabelText(`Personenzahl · Tag ${index + 1}`)
      expect(field).toHaveValue(invalid[index])
      expect(field).toHaveAccessibleDescription(/1 bis 2147483647/)
      expect(screen.getByLabelText(`Tag ${index + 1}`)).toHaveAccessibleDescription(/Rezept auswählen/)
    }
    await fireEvent.update(screen.getByLabelText('Personenzahl · Tag 1'), '1')
    expect(screen.getByLabelText('Personenzahl · Tag 1')).not.toHaveAccessibleDescription()
    expect(screen.getByLabelText('Tag 1')).toHaveAccessibleDescription(/Rezept auswählen/)
    expect(screen.getByLabelText('Personenzahl · Tag 2')).toHaveAccessibleDescription(/1 bis 2147483647/)
    expect(api.createPlan).not.toHaveBeenCalled()
  })

  it('liest nach Offset und sendet bearbeitete Personenzahlen mit Version; Konflikte erhalten den Entwurf', async () => {
    vi.mocked(api.plans).mockResolvedValue(summaries)
    vi.mocked(api.plan).mockResolvedValue({ ...plan, days: [...plan.days].reverse() })
    vi.mocked(api.updatePlan).mockRejectedValueOnce(new RequestError(409, { message: 'Version veraltet' }))
    render(PlannerView)
    await fireEvent.click(await screen.findByRole('button', { name: /Woche ab/ }))
    await fireEvent.click(screen.getByText('Plan bearbeiten'))
    const monday = screen.getByLabelText('Personenzahl · Montag · 28.12.2026')
    const tuesday = screen.getByLabelText('Personenzahl · Dienstag · 29.12.2026')
    expect(monday).toHaveValue('3')
    expect(tuesday).toHaveValue('2')
    await fireEvent.update(monday, '9')
    await fireEvent.click(screen.getByRole('button', { name: 'Änderungen speichern' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Version veraltet')
    expect(monday).toHaveValue('9')
    expect(tuesday).toHaveValue('2')
    expect(api.updatePlan).toHaveBeenCalledWith('p1', expect.objectContaining({
      version: 2,
      entries: expect.arrayContaining([
        { offset: 0, recipeId: 'r1', personCount: 9 },
        { offset: 1, recipeId: 'r1', personCount: 2 },
      ]),
    }))
  })

  it('übernimmt gespeicherte Änderungen und setzt neue Planentwürfe auf drei Personen zurück', async () => {
    vi.mocked(api.plans).mockResolvedValue(summaries)
    const updated = {
      ...plan, version: 3,
      days: plan.days.map((day) => day.offset === 0 ? { ...day, personCount: 6 } : day).reverse(),
    }
    vi.mocked(api.updatePlan).mockResolvedValueOnce(updated)
    render(PlannerView)
    await fireEvent.click(await screen.findByRole('button', { name: /Woche ab/ }))
    await fireEvent.click(screen.getByText('Plan bearbeiten'))
    await fireEvent.update(screen.getByLabelText('Personenzahl · Montag · 28.12.2026'), '6')
    await fireEvent.click(screen.getByRole('button', { name: 'Änderungen speichern' }))
    expect(await screen.findByRole('heading', { name: 'Zutaten für 6 Personen' })).toBeInTheDocument()
    expect(screen.getByLabelText('Personenzahl · Montag · 28.12.2026')).toHaveValue('6')
    expect(screen.getByLabelText('Personenzahl · Dienstag · 29.12.2026')).toHaveValue('2')
    vi.mocked(api.plan).mockResolvedValueOnce(updated)
    await fireEvent.click(screen.getByRole('button', { name: /Woche ab/ }))
    expect(await screen.findByRole('heading', { name: 'Zutaten für 6 Personen' })).toBeInTheDocument()
    expect(screen.getByLabelText('Personenzahl · Dienstag · 29.12.2026')).toHaveValue('2')
    await fireEvent.click(screen.getByRole('button', { name: 'Neuen Plan erstellen' }))
    for (let index = 1; index <= 7; index++) {
      expect(screen.getByLabelText(`Personenzahl · Tag ${index}`)).toHaveValue('3')
    }
  })

  it('ordnet gleichzeitige Serverfehler getrennt zu und löscht nur das korrigierte Feld', async () => {
    vi.mocked(api.plans).mockResolvedValue(summaries)
    vi.mocked(api.updatePlan).mockRejectedValueOnce(new RequestError(400, {
      message: 'Eingaben prüfen',
      fields: {
        'entries[1].recipeId': 'Rezeptfehler',
        'entries[1].personCount': 'Personenfehler',
        'entries[2].personCount': 'Anderer Personenfehler',
      },
    }))
    render(PlannerView)
    await fireEvent.click(await screen.findByRole('button', { name: /Woche ab/ }))
    await fireEvent.click(screen.getByText('Plan bearbeiten'))
    await fireEvent.click(screen.getByRole('button', { name: 'Änderungen speichern' }))
    const recipe = screen.getByLabelText('Dienstag · 29.12.2026')
    const count = screen.getByLabelText('Personenzahl · Dienstag · 29.12.2026')
    expect(recipe).toHaveAccessibleDescription('Rezeptfehler')
    expect(count).toHaveAccessibleDescription('Personenfehler')
    expect(count).toHaveValue('2')
    await fireEvent.update(count, '4')
    expect(count).not.toHaveAccessibleDescription()
    expect(recipe).toHaveAccessibleDescription('Rezeptfehler')
    expect(screen.getByLabelText('Personenzahl · Mittwoch · 30.12.2026')).toHaveAccessibleDescription('Anderer Personenfehler')
  })
})
