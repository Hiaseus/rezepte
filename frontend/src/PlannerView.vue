<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { api, RequestError } from './api'
import type { PlanSummary, Recipe, WeekPlan } from './types'
import PreparationSteps from './PreparationSteps.vue'

const recipes = ref<Recipe[]>([])
const plans = ref<PlanSummary[]>([])
const selectedPlan = ref<WeekPlan | null>(null)
const startDate = ref('')
const selections = ref<string[]>(Array(7).fill(''))
const personCounts = ref<string[]>(Array(7).fill('3'))
const loading = ref(false)
const saving = ref(false)
const openingId = ref('')
const errorMessage = ref('')
const fieldErrors = ref<Record<string, string>>({})
const successMessage = ref('')

const canCreate = computed(() => recipes.value.length > 0)
const startDateError = computed(() => fieldErrors.value.startDate ||
  (startDate.value && !isValidDate(startDate.value) ? invalidDateMessage : ''))

const weekdayNames = ['Montag', 'Dienstag', 'Mittwoch', 'Donnerstag', 'Freitag', 'Samstag', 'Sonntag']
const invalidDateMessage = 'Bitte ein gültiges Startdatum auswählen. Alle sieben Tage müssen in den Jahren 0001 bis 9999 liegen.'

onMounted(loadInitial)

async function loadInitial() {
  loading.value = true
  errorMessage.value = ''
  try {
    const [allRecipes, allPlans] = await Promise.all([api.recipes(), api.plans()])
    recipes.value = allRecipes
    plans.value = allPlans
  } catch (error) {
    handleError(error, 'Rezepte oder gespeicherte Pläne konnten nicht geladen werden.')
  } finally {
    loading.value = false
  }
}

function handleError(error: unknown, fallback: string) {
  if (error instanceof RequestError) {
    errorMessage.value = error.message || fallback
    fieldErrors.value = Object.fromEntries(Object.entries(error.fields).map(([key, value]) => {
      const entryMatch = key.match(/^entries(?:\[(\d+)\]|\.(\d+))\.(recipeId|personCount)$/)
      return [entryMatch ? `${entryMatch[3]}-${entryMatch[1] ?? entryMatch[2]}` : key, value]
    }))
  } else {
    errorMessage.value = fallback
  }
}

function clearStatus() {
  errorMessage.value = ''
  successMessage.value = ''
  fieldErrors.value = {}
}

function clearFieldError(key: string) {
  errorMessage.value = ''
  successMessage.value = ''
  const { [key]: _removed, ...remaining } = fieldErrors.value
  fieldErrors.value = remaining
}

function newPlan() {
  selectedPlan.value = null
  startDate.value = ''
  selections.value = Array(7).fill('')
  personCounts.value = Array(7).fill('3')
  clearStatus()
}

function setPlan(result: WeekPlan) {
  selectedPlan.value = result
  startDate.value = result.startDate
  selections.value = Array.from({ length: 7 }, (_, index) =>
    result.days.find((day) => day.offset === index)?.recipeId ?? '')
  personCounts.value = Array.from({ length: 7 }, (_, index) => {
    const day = result.days.find((item) => item.offset === index)
    return day ? String(day.personCount) : ''
  })
}

async function openPlan(id: string) {
  openingId.value = id
  clearStatus()
  try {
    const result = await api.plan(id)
    setPlan(result)
  } catch (error) {
    handleError(error, 'Der gespeicherte Plan konnte nicht geöffnet werden.')
  } finally {
    openingId.value = ''
  }
}

function isValidDate(value: string): boolean {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value) || value.startsWith('0000-')) return false
  const date = new Date(`${value}T00:00:00Z`)
  if (!Number.isFinite(date.getTime()) || date.toISOString().slice(0, 10) !== value) return false
  date.setUTCDate(date.getUTCDate() + 6)
  return date.getUTCFullYear() <= 9999
}

function validatePlan(): boolean {
  const errors: Record<string, string> = {}
  if (!isValidDate(startDate.value)) errors.startDate = startDate.value ? invalidDateMessage : 'Bitte ein gültiges Startdatum auswählen.'
  if (!canCreate.value) errors.recipes = 'Es gibt noch kein gespeichertes Rezept.'
  selections.value.forEach((recipeId, index) => {
    if (!recipeId) errors[`recipeId-${index}`] = 'Bitte für diesen Tag ein Rezept auswählen.'
    else if (!recipes.value.some((recipe) => recipe.id === recipeId)) {
      errors[`recipeId-${index}`] = 'Dieses Rezept ist nicht verfügbar.'
    }
    const count = personCounts.value[index]
    if (!/^\d+$/.test(count) || Number(count) < 1 || Number(count) > 2147483647) {
      errors[`personCount-${index}`] = 'Bitte eine ganze Personenzahl von 1 bis 2147483647 angeben.'
    }
  })
  fieldErrors.value = errors
  return Object.keys(errors).length === 0
}

async function savePlan() {
  clearStatus()
  if (!validatePlan()) {
    errorMessage.value = 'Der Plan ist unvollständig. Bitte korrigiere die markierten Felder.'
    return
  }
  saving.value = true
  const input = {
    startDate: startDate.value,
    entries: selections.value.map((recipeId, offset) => ({ offset, recipeId, personCount: Number(personCounts.value[offset]) })),
    ...(selectedPlan.value ? { version: selectedPlan.value.version } : {}),
  }
  try {
    const saved = selectedPlan.value
      ? await api.updatePlan(selectedPlan.value.id, input)
      : await api.createPlan(input)
    setPlan(saved)
    successMessage.value = 'Der Wochenplan wurde gespeichert.'
    try {
      plans.value = await api.plans()
    } catch {
      // Das Schreiben war erfolgreich; ein Aktualisierungsfehler darf das nicht umdeuten.
      errorMessage.value = 'Der Plan wurde gespeichert, aber die Übersicht der gespeicherten Pläne konnte nicht aktualisiert werden.'
    }
  } catch (error) {
    handleError(error, 'Der Plan wurde nicht gespeichert. Deine Auswahl ist weiterhin vorhanden.')
  } finally {
    saving.value = false
  }
}

function displayDate(dateText: string): string {
  const date = new Date(`${dateText}T00:00:00Z`)
  return `${String(date.getUTCDate()).padStart(2, '0')}.${String(date.getUTCMonth() + 1).padStart(2, '0')}.${String(date.getUTCFullYear()).padStart(4, '0')}`
}

function dayName(offset: number, dateText?: string): string {
  if (dateText) {
    const date = new Date(`${dateText}T00:00:00Z`)
    return weekdayNames[(date.getUTCDay() + 6) % 7]
  }
  return weekdayNames[offset]
}

function selectorLabel(offset: number): string {
  if (!isValidDate(startDate.value)) return `Tag ${offset + 1}`
  const date = new Date(`${startDate.value}T00:00:00Z`)
  date.setUTCDate(date.getUTCDate() + offset)
  const isoDate = date.toISOString().slice(0, 10)
  return `${dayName(offset, isoDate)} · ${displayDate(isoDate)}`
}

function startNewPlan() {
  newPlan()
}
</script>

<template>
  <section class="planner-layout" aria-label="Wochenplanung">
    <aside class="panel saved-plans">
      <div class="section-heading">
        <div><p class="eyebrow">Gemeinsame Sammlung</p><h2>Gespeicherte Pläne</h2></div>
        <button class="button button-primary button-small" type="button" @click="startNewPlan">+ Neu</button>
      </div>
      <p v-if="loading" class="muted" role="status">Pläne und Rezepte werden geladen…</p>
      <p v-else-if="!plans.length" class="muted">Noch kein Wochenplan gespeichert.</p>
      <ul v-else class="plan-list">
        <li v-for="plan in plans" :key="plan.id">
          <button class="plan-link" type="button" :aria-current="selectedPlan?.id === plan.id ? 'page' : undefined" :disabled="openingId === plan.id" @click="openPlan(plan.id)">
            <span>Woche ab {{ displayDate(plan.startDate) }}</span>
            <small>{{ openingId === plan.id ? 'Wird geöffnet…' : 'Plan öffnen' }}</small>
          </button>
        </li>
      </ul>
    </aside>

    <div class="planner-main">
      <section v-if="!selectedPlan" class="panel planner-editor">
        <p class="eyebrow">Sieben Tage · Personenzahl je Mahlzeit</p>
        <h2>Wochenplan erstellen</h2>
        <p v-if="!canCreate" class="notice notice-warn" role="status">Für einen Wochenplan ist mindestens ein gespeichertes vegetarisches Rezept nötig. Erfasse zuerst ein passendes Rezept.</p>
        <div v-if="errorMessage" class="notice notice-error" role="alert">{{ errorMessage }}</div>
        <div class="field date-field">
          <label for="start-date">Startdatum</label>
          <input id="start-date" v-model="startDate" type="date" :aria-invalid="Boolean(startDateError)" :aria-describedby="startDateError ? 'start-date-error' : undefined" @input="clearFieldError('startDate')">
          <small v-if="startDateError" id="start-date-error" class="field-error">{{ startDateError }}</small>
        </div>
        <p v-if="fieldErrors.recipes" class="field-error" role="alert">{{ fieldErrors.recipes }}</p>
        <div class="day-selectors">
          <div v-for="(recipeId, index) in selections" :key="index" class="day-selector">
            <label :for="`plan-day-${index}`">{{ selectorLabel(index) }}</label>
            <select :id="`plan-day-${index}`" v-model="selections[index]" :aria-invalid="Boolean(fieldErrors[`recipeId-${index}`])" :aria-describedby="fieldErrors[`recipeId-${index}`] ? `day-error-${index}` : undefined" @change="clearFieldError(`recipeId-${index}`)">
              <option value="">Rezept auswählen</option>
              <option v-for="recipe in recipes" :key="recipe.id" :value="recipe.id">{{ recipe.name }}</option>
            </select>
            <small v-if="fieldErrors[`recipeId-${index}`]" :id="`day-error-${index}`" class="field-error">{{ fieldErrors[`recipeId-${index}`] }}</small>
            <label :for="`plan-person-${index}`">Personenzahl · {{ selectorLabel(index) }}</label>
            <input :id="`plan-person-${index}`" v-model="personCounts[index]" type="text" inputmode="numeric" :aria-invalid="Boolean(fieldErrors[`personCount-${index}`])" :aria-describedby="fieldErrors[`personCount-${index}`] ? `person-error-${index}` : undefined" @input="clearFieldError(`personCount-${index}`)">
            <small v-if="fieldErrors[`personCount-${index}`]" :id="`person-error-${index}`" class="field-error">{{ fieldErrors[`personCount-${index}`] }}</small>
          </div>
        </div>
        <p class="muted small">Wiederholungen sind erlaubt. Jede Person zählt als volle Portion, auch ein Kind.</p>
        <button class="button button-primary" type="button" :disabled="saving || !canCreate" @click="savePlan">{{ saving ? 'Wird gespeichert…' : 'Wochenplan speichern' }}</button>
      </section>

      <template v-else>
        <section class="panel plan-summary">
          <div class="section-heading">
            <div><p class="eyebrow">Gespeicherter Wochenplan</p><h2>Woche ab {{ displayDate(selectedPlan.startDate) }}</h2></div>
            <button class="button button-quiet" type="button" @click="newPlan">Neuen Plan erstellen</button>
          </div>
          <div v-if="errorMessage" class="notice notice-error" role="alert">{{ errorMessage }}</div>
          <p v-if="successMessage" class="notice notice-success" role="status">{{ successMessage }}</p>
          <div class="week-days">
            <article v-for="day in selectedPlan.days" :key="day.offset" class="day-card">
              <div class="day-title">
                <h3>{{ dayName(day.offset, day.date) }}</h3>
                <time :datetime="day.date">{{ displayDate(day.date) }}</time>
              </div>
              <h4>{{ day.recipeName }}</h4>
              <PreparationSteps :instructions="day.instructions" />
              <h5>Zutaten für {{ day.personCount }} {{ day.personCount === 1 ? 'Person' : 'Personen' }}</h5>
              <ul class="compact-list">
                <li v-for="(ingredient, index) in day.ingredients" :key="`${ingredient.name}-${ingredient.unit}-${index}`">
                  {{ ingredient.name }} — {{ ingredient.amount }} {{ ingredient.unit }}
                </li>
              </ul>
            </article>
          </div>
          <section class="shopping-card" aria-labelledby="shopping-heading">
            <div>
              <p class="eyebrow">Alle sieben Mahlzeiten</p>
              <h3 id="shopping-heading">Einkaufsliste</h3>
            </div>
            <p class="rounding-note">Gramm (g) werden auf ganze Gramm gerundet; sehr kleine Mengen erscheinen als „&lt; 1 g“. Andere Einheiten werden auf maximal drei Nachkommastellen gerundet; sehr kleine Mengen erscheinen als „&lt; 0,001“ mit Einheit. Die Summe wird erst nach dem Addieren gerundet und kann von den angezeigten Tageswerten abweichen.</p>
            <ul v-if="selectedPlan.shoppingList.length" class="shopping-list">
              <li v-for="(item, index) in selectedPlan.shoppingList" :key="`${item.name}-${item.unit}-${index}`">
                <span>{{ item.name }}</span><strong>{{ item.amount }} {{ item.unit }}</strong>
              </li>
            </ul>
            <p v-else class="muted">Für diesen Plan liegen keine Einkaufsangaben vor.</p>
          </section>
          <details class="edit-plan">
            <summary>Plan bearbeiten</summary>
            <p class="muted">Änderungen werden nur nach erneutem Speichern übernommen.</p>
            <div class="field date-field">
              <label for="edit-start-date">Startdatum</label>
              <input id="edit-start-date" v-model="startDate" type="date" :aria-invalid="Boolean(startDateError)" :aria-describedby="startDateError ? 'edit-start-date-error' : undefined" @input="clearFieldError('startDate')">
              <small v-if="startDateError" id="edit-start-date-error" class="field-error">{{ startDateError }}</small>
            </div>
            <div class="day-selectors">
              <div v-for="(recipeId, index) in selections" :key="index" class="day-selector">
                <label :for="`edit-plan-day-${index}`">{{ selectorLabel(index) }}</label>
                <select :id="`edit-plan-day-${index}`" v-model="selections[index]" :aria-invalid="Boolean(fieldErrors[`recipeId-${index}`])" :aria-describedby="fieldErrors[`recipeId-${index}`] ? `edit-day-error-${index}` : undefined" @change="clearFieldError(`recipeId-${index}`)">
                  <option value="">Rezept auswählen</option>
                  <option v-for="recipe in recipes" :key="recipe.id" :value="recipe.id">{{ recipe.name }}</option>
                </select>
                <small v-if="fieldErrors[`recipeId-${index}`]" :id="`edit-day-error-${index}`" class="field-error">{{ fieldErrors[`recipeId-${index}`] }}</small>
                <label :for="`edit-plan-person-${index}`">Personenzahl · {{ selectorLabel(index) }}</label>
                <input :id="`edit-plan-person-${index}`" v-model="personCounts[index]" type="text" inputmode="numeric" :aria-invalid="Boolean(fieldErrors[`personCount-${index}`])" :aria-describedby="fieldErrors[`personCount-${index}`] ? `edit-person-error-${index}` : undefined" @input="clearFieldError(`personCount-${index}`)">
                <small v-if="fieldErrors[`personCount-${index}`]" :id="`edit-person-error-${index}`" class="field-error">{{ fieldErrors[`personCount-${index}`] }}</small>
              </div>
            </div>
            <button class="button button-primary" type="button" :disabled="saving" @click="savePlan">{{ saving ? 'Wird gespeichert…' : 'Änderungen speichern' }}</button>
          </details>
        </section>
      </template>
    </div>
  </section>
</template>
