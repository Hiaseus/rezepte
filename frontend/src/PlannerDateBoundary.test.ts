import { fireEvent, render, screen } from '@testing-library/vue'
import { expect, it, vi } from 'vitest'
import PlannerView from './PlannerView.vue'
import { api } from './api'

vi.mock('./api', async () => {
  const actual = await vi.importActual<typeof import('./api')>('./api')
  return {
    ...actual,
    api: {
      recipes: vi.fn().mockResolvedValue([{ id: 'r', name: 'Rezept' }]),
      plans: vi.fn().mockResolvedValue([]),
      createPlan: vi.fn().mockRejectedValue(new actual.RequestError(400, {
        message: 'Bitte die markierten Eingaben korrigieren.',
        fields: { startDate: 'Bitte gültiges Datum im Format YYYY-MM-DD angeben.' },
      })),
    },
  }
})

it('zeigt an der Jahresgrenze korrekte Tage oder markiert das Datum als ungültig', async () => {
  render(PlannerView)
  await screen.findAllByRole('option', { name: 'Rezept' })
  await fireEvent.update(screen.getByLabelText('Startdatum'), '9999-12-31')
  const invalid = screen.getByLabelText('Startdatum').getAttribute('aria-invalid') === 'true'
  const label = document.querySelector('label[for="plan-person-6"]')?.textContent?.trim()
  expect({ invalid, label }).toEqual(
    invalid ? expect.objectContaining({ invalid: true })
      : { invalid: false, label: 'Personenzahl · Donnerstag · 06.01.10000' },
  )
})

it('zeigt die serverseitige Ablehnung des Datums am Feld', async () => {
  render(PlannerView)
  await screen.findAllByRole('option', { name: 'Rezept' })
  for (let day = 1; day <= 7; day++) {
    await fireEvent.update(screen.getByLabelText(`Tag ${day}`), 'r')
  }
  await fireEvent.update(screen.getByLabelText('Startdatum'), '2026-12-26')
  await fireEvent.click(screen.getByRole('button', { name: 'Wochenplan speichern' }))
  expect(api.createPlan).toHaveBeenCalled()
  expect(await screen.findByText('Bitte gültiges Datum im Format YYYY-MM-DD angeben.')).toBeInTheDocument()
  expect(screen.getByLabelText('Startdatum')).toHaveAccessibleDescription(/gültiges Datum/)
})

it('lehnt ein überlaufendes Datum lokal ab und zeigt keine irreführende Tagesvorschau', async () => {
  render(PlannerView)
  await screen.findAllByRole('option', { name: 'Rezept' })
  for (let day = 1; day <= 7; day++) {
    await fireEvent.update(screen.getByLabelText(`Tag ${day}`), 'r')
  }
  await fireEvent.update(screen.getByLabelText('Startdatum'), '9999-12-31')
  expect(screen.getByLabelText('Startdatum')).toHaveAccessibleDescription(/0001 bis 9999/)
  expect(screen.getByLabelText('Personenzahl · Tag 7')).toBeInTheDocument()
  await fireEvent.click(screen.getByRole('button', { name: 'Wochenplan speichern' }))
  expect(api.createPlan).not.toHaveBeenCalled()
  expect(screen.getByLabelText('Startdatum')).toHaveAttribute('aria-invalid', 'true')
})

it('zeigt den spätesten zulässigen Wochenbeginn und den ersten zulässigen Tag korrekt', async () => {
  render(PlannerView)
  await screen.findAllByRole('option', { name: 'Rezept' })
  const date = screen.getByLabelText('Startdatum')
  await fireEvent.update(date, '9999-12-25')
  expect(date).toHaveAttribute('aria-invalid', 'false')
  expect(screen.getByLabelText(/Personenzahl · .*31\.12\.9999/)).toBeInTheDocument()
  await fireEvent.update(date, '9999-12-26')
  expect(date).toHaveAttribute('aria-invalid', 'true')
  expect(screen.getByLabelText('Personenzahl · Tag 7')).toBeInTheDocument()
  await fireEvent.update(date, '0001-01-01')
  expect(date).toHaveAttribute('aria-invalid', 'false')
  expect(screen.getByLabelText(/Personenzahl · .*01\.01\.0001/)).toBeInTheDocument()
  expect(screen.getByLabelText(/Personenzahl · .*07\.01\.0001/)).toBeInTheDocument()
  await fireEvent.update(date, '2024-02-27')
  expect(screen.getByLabelText(/Personenzahl · .*29\.02\.2024/)).toBeInTheDocument()
  expect(screen.getByLabelText(/Personenzahl · .*04\.03\.2024/)).toBeInTheDocument()
})

it('erlaubt nach Korrektur des Überlaufs den letzten gültigen Wochenbeginn', async () => {
  render(PlannerView)
  await screen.findAllByRole('option', { name: 'Rezept' })
  for (let day = 1; day <= 7; day++) {
    await fireEvent.update(screen.getByLabelText(`Tag ${day}`), 'r')
  }
  const date = screen.getByLabelText('Startdatum')
  await fireEvent.update(date, '9999-12-26')
  await fireEvent.click(screen.getByRole('button', { name: 'Wochenplan speichern' }))
  expect(api.createPlan).not.toHaveBeenCalled()
  await fireEvent.update(date, '9999-12-25')
  expect(date).toHaveAttribute('aria-invalid', 'false')
  expect(screen.getByLabelText(/Personenzahl · .*31\.12\.9999/)).toBeInTheDocument()
  await fireEvent.click(screen.getByRole('button', { name: 'Wochenplan speichern' }))
  expect(api.createPlan).toHaveBeenCalledWith(expect.objectContaining({ startDate: '9999-12-25' }))
})
