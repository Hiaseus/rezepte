<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { api, RequestError } from './api'
import type { Recipe } from './types'
import PlannerView from './PlannerView.vue'
import PreparationSteps from './PreparationSteps.vue'
import RecipeWizard from './RecipeWizard.vue'

const page = ref<'recipes' | 'planner'>('recipes')
const recipes = ref<Recipe[]>([])
const editingRecipe = ref<Recipe | null>(null)
const selectedRecipe = ref<Recipe | null>(null)
const editing = ref(false)
const loading = ref(false)
const errorMessage = ref('')
const successMessage = ref('')
let recipesRequest = 0

onMounted(loadRecipes)

async function loadRecipes() {
  const request = ++recipesRequest
  loading.value = true
  errorMessage.value = ''
  try {
    const result = await api.recipes()
    if (request === recipesRequest) recipes.value = result
  } catch (error) {
    if (request === recipesRequest) {
      errorMessage.value = error instanceof RequestError
        ? error.message
        : 'Rezepte konnten nicht geladen werden. Bitte versuche es erneut.'
    }
  } finally {
    if (request === recipesRequest) loading.value = false
  }
}

function showRecipes() {
  const returning = page.value !== 'recipes'
  page.value = 'recipes'
  editing.value = false
  selectedRecipe.value = null
  if (returning) void loadRecipes()
}

function createRecipe() {
  editing.value = true
  editingRecipe.value = null
  selectedRecipe.value = null
  errorMessage.value = ''
  successMessage.value = ''
}

function editRecipe(recipe: Recipe) {
  editingRecipe.value = recipe
  editing.value = true
  errorMessage.value = ''
  successMessage.value = ''
}

async function recipeSaved(recipe: Recipe) {
  editing.value = false
  editingRecipe.value = null
  selectedRecipe.value = null
  successMessage.value = `„${recipe.name}“ wurde gespeichert.`
  await loadRecipes()
}

function cancelEdit() {
  editing.value = false
  editingRecipe.value = null
}
</script>

<template>
  <div class="app-shell">
    <header class="site-header">
      <a class="brand" href="#" aria-label="Zur Startseite" @click.prevent="showRecipes">
        <span class="brand-mark" aria-hidden="true">✳</span>
        <span><strong>Woche für Woche</strong><small>vegetarisch planen</small></span>
      </a>
      <nav class="main-nav" aria-label="Hauptnavigation">
        <button type="button" :aria-current="page === 'recipes' ? 'page' : undefined" @click="showRecipes">Rezepte</button>
        <button type="button" :aria-current="page === 'planner' ? 'page' : undefined" @click="page = 'planner'; editing = false">Wochenplanung</button>
      </nav>
    </header>

    <main>
      <section v-if="page === 'recipes' && !editing && !selectedRecipe" class="page-intro">
        <div><p class="eyebrow">Gemeinsam gut essen</p><h1>Deine Rezeptesammlung</h1><p>Rezepte pflegen und daraus einen Wochenplan mit Personenzahl je Tag zusammenstellen.</p></div>
        <button class="button button-primary" type="button" @click="createRecipe">+ Rezept erfassen</button>
      </section>
      <p v-if="page === 'recipes' && successMessage" class="notice notice-success" role="status">{{ successMessage }}</p>
      <p v-if="page === 'recipes' && errorMessage && !editing" class="notice notice-error" role="alert">{{ errorMessage }} <button class="text-button" type="button" @click="loadRecipes">Erneut versuchen</button></p>
      <RecipeWizard v-if="page === 'recipes' && editing" :recipe="editingRecipe" @saved="recipeSaved" @cancel="cancelEdit" />
      <section v-else-if="page === 'recipes' && !selectedRecipe" class="recipe-section">
        <p v-if="loading" class="panel muted" role="status">Rezepte werden geladen…</p>
        <div v-else-if="recipes.length" class="recipe-grid">
          <article v-for="recipe in recipes" :key="recipe.id" class="panel recipe-card">
            <h2><button class="recipe-name" type="button" @click="selectedRecipe = recipe">{{ recipe.name }}</button></h2>
          </article>
        </div>
        <div v-else class="panel empty-state">
          <span aria-hidden="true" class="empty-icon">✳</span>
          <h2>Noch keine Rezepte</h2>
          <p>Erfasse ein vegetarisches Rezept manuell oder starte mit der Vorschau eines Rezept-Links.</p>
          <button class="button button-primary" type="button" @click="createRecipe">Erstes Rezept erfassen</button>
        </div>
      </section>
      <section v-else-if="page === 'recipes' && selectedRecipe" class="panel recipe-detail" aria-labelledby="recipe-detail-heading">
        <div class="section-heading">
          <h1 id="recipe-detail-heading">{{ selectedRecipe.name }}</h1>
          <button class="button button-quiet" type="button" @click="selectedRecipe = null">Zurück zur Rezeptliste</button>
        </div>
        <p class="muted">{{ selectedRecipe.portions }} Portionen</p>
        <h2>Zutaten</h2>
        <ul class="compact-list">
          <li v-for="(ingredient, index) in selectedRecipe.ingredients" :key="index">{{ ingredient.name }} · {{ ingredient.amount }} {{ ingredient.unit }}</li>
        </ul>
        <h2>Zubereitung</h2>
        <PreparationSteps :instructions="selectedRecipe.instructions" />
        <button class="button button-secondary" type="button" @click="editRecipe(selectedRecipe)">Rezept bearbeiten</button>
      </section>
      <PlannerView v-else />
    </main>
    <footer class="site-footer">Alle Daten werden gemeinsam über den lokalen Wochenplan-Server gespeichert.</footer>
  </div>
</template>
