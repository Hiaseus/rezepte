<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { api, RequestError } from './api'
import type { ImportDraft, Recipe, RecipeInput } from './types'
import PreparationSteps from './PreparationSteps.vue'

const props = defineProps<{ recipe?: Recipe | null }>()
const emit = defineEmits<{
  saved: [recipe: Recipe]
  cancel: []
}>()

type IngredientDraft = { name: string; amount: string; unit: string; raw?: string }
type FormDraft = {
  name: string
  portions: string
  instructions: string
  sourceUrl: string
  sourceNote: string
  ingredients: IngredientDraft[]
}

const emptyDraft = (): FormDraft => ({
  name: '',
  portions: '',
  instructions: '',
  sourceUrl: '',
  sourceNote: '',
  ingredients: [{ name: '', amount: '', unit: '' }],
})

const form = reactive<FormDraft>(emptyDraft())
const step = ref(1)
const importMode = ref(false)
const importUrl = ref('')
let importUrlRevision = 0
let importRequestGeneration = 0
watch(importUrl, () => {
  importUrlRevision++
}, { flush: 'sync' })
const loading = ref(false)
const saving = ref(false)
const errorMessage = ref('')
const fieldErrors = ref<Record<string, string>>({})
const warnings = ref<string[]>([])
const editing = computed(() => Boolean(props.recipe))
const safeSourceUrl = computed(() => {
  try {
    const url = new URL(form.sourceUrl.trim())
    return url.protocol === 'http:' || url.protocol === 'https:' ? url.href : ''
  } catch {
    return ''
  }
})
const stepNames = ['Grunddaten', 'Zutaten', 'Zubereitung', 'Prüfen']

function resetForm(recipe?: Recipe | null) {
  Object.assign(form, recipe ? {
    name: recipe.name,
    portions: recipe.portions,
    instructions: recipe.instructions,
    sourceUrl: recipe.sourceUrl || '',
    sourceNote: recipe.sourceNote || '',
    ingredients: recipe.ingredients.map((ingredient) => ({ ...ingredient })),
  } : emptyDraft())
}

watch(() => props.recipe, (recipe) => {
  resetForm(recipe)
  step.value = 1
  errorMessage.value = ''
  fieldErrors.value = {}
}, { immediate: true })

function normalizedNumber(value: string): string {
  return value.trim().replace(',', '.')
}

function positiveDecimal(value: string): boolean {
  const normalized = normalizedNumber(value)
  if (!/^\d+(?:\.\d+)?$/.test(normalized)) return false
  return /[1-9]/.test(normalized)
}

function decimalWithinLimits(value: string): boolean {
  return /^\d{1,12}(?:\.\d{1,12})?$/.test(normalizedNumber(value))
}

function blankText(value: string): boolean {
  // Java Character.isWhitespace umfasst zusätzlich U+001C bis U+001F.
  return /^[\s\u001c-\u001f]*$/u.test(value)
}

function validateStep(which: number): boolean {
  const errors: Record<string, string> = {}
  if (which === 1) {
    if (blankText(form.name)) errors.name = 'Bitte einen Rezeptnamen angeben.'
    else if (form.name.trim().length > 255) errors.name = 'Der Rezeptname darf höchstens 255 Zeichen lang sein.'
    if (!positiveDecimal(form.portions)) errors.portions = 'Portionen müssen eine positive Zahl sein.'
    else if (!decimalWithinLimits(form.portions)) errors.portions = 'Portionen dürfen höchstens 12 Vor- und 12 Nachkommastellen haben.'
  }
  if (which === 2) {
    if (!form.ingredients.length) errors.ingredients = 'Mindestens eine Zutat ist erforderlich.'
    else if (form.ingredients.length > 200) errors.ingredients = 'Höchstens 200 Zutaten sind erlaubt. Bitte entferne überzählige Zutaten.'
    form.ingredients.forEach((ingredient, index) => {
      if (blankText(ingredient.name)) errors[`ingredients.${index}.name`] = 'Bitte den Namen dieser Zutat angeben.'
      else if (ingredient.name.trim().length > 255) errors[`ingredients.${index}.name`] = 'Der Zutatenname darf höchstens 255 Zeichen lang sein.'
      if (!positiveDecimal(ingredient.amount)) errors[`ingredients.${index}.amount`] = 'Die Menge muss eine positive Zahl sein.'
      else if (!decimalWithinLimits(ingredient.amount)) errors[`ingredients.${index}.amount`] = 'Die Menge darf höchstens 12 Vor- und 12 Nachkommastellen haben.'
      if (blankText(ingredient.unit)) errors[`ingredients.${index}.unit`] = 'Bitte eine Einheit angeben.'
      else if (ingredient.unit.length > 40) errors[`ingredients.${index}.unit`] = 'Die Einheit darf höchstens 40 Zeichen lang sein.'
    })
  }
  if (which === 3) {
    if (blankText(form.instructions)) errors.instructions = 'Bitte die Zubereitung angeben.'
    else if (form.instructions.trim().length > 20000) errors.instructions = 'Die Zubereitung darf höchstens 20000 Zeichen lang sein.'
    if (form.sourceUrl.trim().length > 2048) errors.sourceUrl = 'Der Quell-Link darf höchstens 2048 Zeichen lang sein.'
    if (form.sourceNote.trim().length > 5000) errors.sourceNote = 'Der Quellenhinweis darf höchstens 5000 Zeichen lang sein.'
  }
  fieldErrors.value = errors
  return Object.keys(errors).length === 0
}

function nextStep() {
  errorMessage.value = ''
  if (validateStep(step.value)) step.value = Math.min(4, step.value + 1)
}
function previousStep() {
  errorMessage.value = ''
  step.value = Math.max(1, step.value - 1)
}
function addIngredient() {
  if (form.ingredients.length < 200) form.ingredients.push({ name: '', amount: '', unit: '' })
}
function removeIngredient(index: number) {
  if (form.ingredients.length > 1) form.ingredients.splice(index, 1)
}

function closeImport() {
  importRequestGeneration++
  loading.value = false
  importMode.value = false
}

async function previewImport() {
  if (loading.value) return
  errorMessage.value = ''
  fieldErrors.value = {}
  if (!importUrl.value.trim()) {
    fieldErrors.value = { url: 'Bitte einen Rezept-Link eingeben.' }
    return
  }
  loading.value = true
  const requestedRevision = importUrlRevision
  const generation = ++importRequestGeneration
  try {
    const result = await api.previewImport(importUrl.value.trim())
    if (generation !== importRequestGeneration) return
    if (requestedRevision !== importUrlRevision) {
      errorMessage.value = 'Der Rezept-Link wurde während des Abrufs geändert. Die Vorschau wurde verworfen.'
      return
    }
    applyImport(result)
    importMode.value = false
    step.value = 1
  } catch (error) {
    if (generation !== importRequestGeneration) return
    if (requestedRevision !== importUrlRevision) {
      errorMessage.value = 'Der Rezept-Link wurde während des Abrufs geändert. Die Vorschau wurde verworfen.'
    } else {
      showRequestError(error, 'Der Rezept-Link konnte nicht importiert werden. Du kannst die Angaben weiterhin manuell erfassen.')
    }
  } finally {
    if (generation === importRequestGeneration) loading.value = false
  }
}

function applyImport(result: ImportDraft) {
  Object.assign(form, {
    name: result.name || '',
    portions: result.portions || '',
    instructions: result.instructions || '',
    sourceUrl: result.sourceUrl || importUrl.value.trim(),
    sourceNote: result.sourceNote || '',
    ingredients: result.ingredients.length
      ? result.ingredients.map((item) => ({
          name: item.name || '',
          amount: item.amount || '',
          unit: item.unit || '',
          raw: item.raw || '',
        }))
      : [{ name: '', amount: '', unit: '' }],
  })
  warnings.value = result.warnings || []
  importUrl.value = result.sourceUrl || importUrl.value
  fieldErrors.value = {}
  errorMessage.value = ''
}

function showRequestError(error: unknown, fallback: string) {
  if (error instanceof RequestError) {
    errorMessage.value = error.message || fallback
    fieldErrors.value = Object.fromEntries(
      Object.entries(error.fields).map(([key, value]) => [key.replace(/\[(\d+)\]/g, '.$1'), value]),
    )
  } else {
    errorMessage.value = fallback
  }
}

async function saveRecipe() {
  if (!validateStep(1) || !validateStep(2) || !validateStep(3)) {
    const invalid = Object.keys(fieldErrors.value)[0] || ''
    step.value = invalid.startsWith('ingredients') ? 2 : ['instructions', 'sourceUrl', 'sourceNote'].includes(invalid) ? 3 : 1
    errorMessage.value = 'Bitte korrigiere die markierten Angaben.'
    return
  }
  saving.value = true
  errorMessage.value = ''
  const value: RecipeInput = {
    name: form.name.trim(),
    portions: normalizedNumber(form.portions),
    instructions: form.instructions.trim(),
    sourceUrl: form.sourceUrl.trim(),
    sourceNote: form.sourceNote.trim(),
    ingredients: form.ingredients.map(({ name, amount, unit }) => ({
      name: name.trim(), amount: normalizedNumber(amount), unit,
    })),
    ...(props.recipe ? { id: props.recipe.id, version: props.recipe.version } : {}),
  }
  try {
    const saved = props.recipe
      ? await api.updateRecipe(props.recipe.id, value)
      : await api.createRecipe(value)
    emit('saved', saved)
    errorMessage.value = ''
  } catch (error) {
    showRequestError(error, 'Das Rezept wurde nicht gespeichert. Deine Eingaben sind weiterhin vorhanden.')
    const keys = Object.keys(fieldErrors.value)
    if (keys.some((key) => key.startsWith('ingredients'))) step.value = 2
    else if (keys.some((key) => ['instructions', 'sourceUrl', 'sourceNote'].includes(key))) step.value = 3
    else if (keys.length) step.value = 1
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <section class="panel wizard" aria-labelledby="recipe-heading">
    <div class="section-heading">
      <div>
        <p class="eyebrow">{{ editing ? 'Rezept bearbeiten' : 'Rezeptwerkstatt' }}</p>
        <h2 id="recipe-heading">{{ editing ? form.name : 'Ein Rezept erfassen' }}</h2>
      </div>
      <button class="button button-quiet" type="button" @click="emit('cancel')">{{ editing ? 'Zurück zum Rezept' : 'Zurück zur Rezeptliste' }}</button>
    </div>

    <button v-if="!editing && step === 1 && !importMode && !warnings.length" class="button button-secondary import-toggle" type="button" @click="importMode = true">Rezept-Link als Entwurf importieren</button>
    <div v-if="!editing && importMode" class="import-card">
      <div class="section-heading">
        <h3>Rezept-Link importieren</h3>
        <button class="text-button" type="button" @click="closeImport">Import schließen</button>
      </div>
      <p>Der Import erstellt einen bearbeitbaren, ungespeicherten Entwurf.</p>
      <form class="import-form" @submit.prevent="previewImport">
        <label for="import-url">Öffentlicher Rezept-Link</label>
        <input id="import-url" v-model="importUrl" type="url" autocomplete="url" placeholder="https://…" :aria-invalid="Boolean(fieldErrors.url)" :aria-describedby="fieldErrors.url ? 'import-url-error' : undefined">
        <p v-if="fieldErrors.url" id="import-url-error" class="field-error">{{ fieldErrors.url }}</p>
        <button class="button button-secondary" type="submit" :disabled="loading">{{ loading ? 'Import wird geprüft…' : 'Vorschau abrufen' }}</button>
      </form>
    </div>

    <div v-if="warnings.length" class="notice notice-warn" role="status">
      <strong>Bitte importierte Angaben prüfen.</strong>
      <ul><li v-for="warning in warnings" :key="warning">{{ warning }}</li></ul>
      <p>Unklare Rohzutaten sind im Schritt „Zutaten“ prüfbar. Der Import ist noch nicht gespeichert.</p>
    </div>
    <div v-if="errorMessage" class="notice notice-error" role="alert">{{ errorMessage }}</div>

    <template v-if="!importMode || editing">
    <nav class="stepper" aria-label="Rezept-Erfassungsschritte">
      <button v-for="(label, index) in stepNames" :key="label" type="button" :aria-current="step === index + 1 ? 'step' : undefined" :class="{ active: step === index + 1, complete: step > index + 1 }" @click="index + 1 < step ? step = index + 1 : undefined">
        <span>{{ index + 1 }}</span>{{ label }}
      </button>
    </nav>

    <form class="wizard-form" novalidate @submit.prevent="step === 4 ? saveRecipe() : nextStep()">
      <fieldset v-if="step === 1">
        <legend>Grunddaten</legend>
        <div class="field">
          <label for="recipe-name">Rezeptname</label>
          <input id="recipe-name" v-model="form.name" required :aria-invalid="Boolean(fieldErrors.name)" :aria-describedby="fieldErrors.name ? 'name-error' : undefined">
          <small v-if="fieldErrors.name" id="name-error" class="field-error">{{ fieldErrors.name }}</small>
        </div>
        <div class="field">
          <label for="recipe-portions">Rezeptportionen</label>
          <input id="recipe-portions" v-model="form.portions" required inputmode="decimal" placeholder="z. B. 4" :aria-invalid="Boolean(fieldErrors.portions)" :aria-describedby="fieldErrors.portions ? 'portions-error' : undefined">
          <small v-if="fieldErrors.portions" id="portions-error" class="field-error">{{ fieldErrors.portions }}</small>
          <small>Mengen beziehen sich auf diese Portionenzahl.</small>
        </div>
        <p class="muted small">Du bist für die vegetarische Eignung verantwortlich; Zutaten werden nicht automatisch geprüft.</p>
      </fieldset>

      <fieldset v-else-if="step === 2">
        <legend>Zutaten</legend>
        <p class="muted">Ein bis 200 Zutaten mit Name, positiver Menge und Einheit sind erforderlich.</p>
        <p v-if="fieldErrors.ingredients" class="field-error" role="alert">{{ fieldErrors.ingredients }}</p>
        <div v-for="(ingredient, index) in form.ingredients" :key="index" class="ingredient-editor">
          <h3>Zutat {{ index + 1 }}</h3>
          <div class="ingredient-fields">
            <div class="field">
              <label :for="`ingredient-${index}-name`">Zutat {{ index + 1 }} Name</label>
              <input :id="`ingredient-${index}-name`" v-model="ingredient.name" required :aria-invalid="Boolean(fieldErrors[`ingredients.${index}.name`])" :aria-describedby="fieldErrors[`ingredients.${index}.name`] ? `ingredient-${index}-name-error` : undefined">
              <small v-if="fieldErrors[`ingredients.${index}.name`]" :id="`ingredient-${index}-name-error`" class="field-error">{{ fieldErrors[`ingredients.${index}.name`] }}</small>
            </div>
            <div class="field">
              <label :for="`ingredient-${index}-amount`">Zutat {{ index + 1 }} Menge</label>
              <input :id="`ingredient-${index}-amount`" v-model="ingredient.amount" required inputmode="decimal" placeholder="z. B. 400" :aria-invalid="Boolean(fieldErrors[`ingredients.${index}.amount`])" :aria-describedby="fieldErrors[`ingredients.${index}.amount`] ? `ingredient-${index}-amount-error` : undefined">
              <small v-if="fieldErrors[`ingredients.${index}.amount`]" :id="`ingredient-${index}-amount-error`" class="field-error">{{ fieldErrors[`ingredients.${index}.amount`] }}</small>
            </div>
            <div class="field">
              <label :for="`ingredient-${index}-unit`">Zutat {{ index + 1 }} Einheit</label>
              <input :id="`ingredient-${index}-unit`" v-model="ingredient.unit" required placeholder="z. B. g" :aria-invalid="Boolean(fieldErrors[`ingredients.${index}.unit`])" :aria-describedby="fieldErrors[`ingredients.${index}.unit`] ? `ingredient-${index}-unit-error` : undefined">
              <small v-if="fieldErrors[`ingredients.${index}.unit`]" :id="`ingredient-${index}-unit-error`" class="field-error">{{ fieldErrors[`ingredients.${index}.unit`] }}</small>
            </div>
          </div>
          <details v-if="ingredient.raw">
            <summary>Importierte Rohangabe prüfen</summary>
            <p class="raw-ingredient">{{ ingredient.raw }}</p>
            <p class="muted small">Die erkannte Menge und Einheit oben bei Bedarf korrigieren.</p>
          </details>
          <button v-if="form.ingredients.length > 1" class="text-button danger-text" type="button" @click="removeIngredient(index)">Zutat entfernen</button>
        </div>
        <button class="button button-secondary" type="button" :disabled="form.ingredients.length >= 200" @click="addIngredient">+ Zutat hinzufügen</button>
      </fieldset>

      <fieldset v-else-if="step === 3">
        <legend>Zubereitung und Quelle</legend>
        <div class="field">
          <label for="instructions">Zubereitung</label>
          <textarea id="instructions" v-model="form.instructions" required rows="7" :aria-invalid="Boolean(fieldErrors.instructions)" :aria-describedby="fieldErrors.instructions ? 'instructions-error' : undefined"></textarea>
          <small>Jede Zeile wird als eigener Zubereitungsschritt angezeigt.</small>
          <small v-if="fieldErrors.instructions" id="instructions-error" class="field-error">{{ fieldErrors.instructions }}</small>
        </div>
        <div class="field">
          <label for="source-url">Quell-Link (optional)</label>
          <input id="source-url" v-model="form.sourceUrl" type="url" autocomplete="url" :aria-invalid="Boolean(fieldErrors.sourceUrl)" :aria-describedby="fieldErrors.sourceUrl ? 'source-url-error' : undefined">
          <small v-if="fieldErrors.sourceUrl" id="source-url-error" class="field-error">{{ fieldErrors.sourceUrl }}</small>
        </div>
        <div class="field">
          <label for="source-note">Quellen-/Lizenzhinweis (optional)</label>
          <textarea id="source-note" v-model="form.sourceNote" rows="2" :aria-invalid="Boolean(fieldErrors.sourceNote)" :aria-describedby="fieldErrors.sourceNote ? 'source-note-error' : undefined"></textarea>
          <small v-if="fieldErrors.sourceNote" id="source-note-error" class="field-error">{{ fieldErrors.sourceNote }}</small>
        </div>
      </fieldset>

      <fieldset v-else>
        <legend>Zusammenfassung prüfen</legend>
        <p class="muted">Prüfe alle Angaben. Über „Zurück“ kannst du jeden Abschnitt korrigieren. Erst „Rezept speichern“ sendet die Angaben zur API.</p>
        <dl class="review-list">
          <div><dt>Name</dt><dd>{{ form.name || '—' }}</dd></div>
          <div><dt>Portionen</dt><dd>{{ form.portions || '—' }}</dd></div>
          <div><dt>Zutaten</dt><dd><ul><li v-for="(ingredient, index) in form.ingredients" :key="index">{{ ingredient.name || '(Name fehlt)' }} – {{ ingredient.amount || '(Menge fehlt)' }} {{ ingredient.unit }}<span v-if="ingredient.raw" class="raw-inline"> · Rohangabe: {{ ingredient.raw }}</span></li></ul></dd></div>
          <div><dt>Zubereitung</dt><dd><PreparationSteps :instructions="form.instructions" /></dd></div>
          <div v-if="form.sourceUrl"><dt>Quelle</dt><dd><a v-if="safeSourceUrl" :href="safeSourceUrl" target="_blank" rel="noopener noreferrer">{{ form.sourceUrl }}</a><span v-else>{{ form.sourceUrl }}</span></dd></div>
          <div v-if="form.sourceNote"><dt>Quellenhinweis</dt><dd>{{ form.sourceNote }}</dd></div>
        </dl>
        <div v-if="Object.keys(fieldErrors).length" class="notice notice-error" role="alert">
          <p>Bitte korrigiere die folgenden Angaben:</p>
          <ul><li v-for="(message, key) in fieldErrors" :key="key">{{ message }}</li></ul>
        </div>
      </fieldset>

      <div class="form-actions">
        <button v-if="step > 1" class="button button-quiet" type="button" @click="previousStep">Zurück</button>
        <span v-else></span>
        <button v-if="step < 4" class="button button-primary" type="submit">Weiter</button>
        <button v-else class="button button-primary" type="submit" :disabled="saving">{{ saving ? 'Wird gespeichert…' : editing ? 'Änderungen speichern' : 'Rezept speichern' }}</button>
      </div>
    </form>
    </template>
  </section>
</template>
