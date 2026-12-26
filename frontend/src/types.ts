export interface Ingredient {
  name: string
  amount: string
  unit: string
}

export interface Recipe {
  id: string
  version: number
  name: string
  portions: string
  instructions: string
  sourceUrl: string
  sourceNote: string
  ingredients: Ingredient[]
}

export interface RecipeInput extends Omit<Recipe, 'id' | 'version'> {
  id?: string
  version?: number
}

export interface ImportedIngredient extends Ingredient {
  raw: string
}

export interface ImportDraft {
  name: string
  portions: string
  instructions: string
  sourceUrl: string
  sourceNote: string
  ingredients: ImportedIngredient[]
  warnings: string[]
}

export interface PlanSummary {
  id: string
  version: number
  startDate: string
}

export interface PlanEntryInput {
  offset: number
  recipeId: string
  personCount: number
}

export interface PlanIngredient extends Ingredient {}

export interface PlanDay {
  offset: number
  date: string
  recipeId: string
  personCount: number
  recipeName: string
  instructions: string
  ingredients: PlanIngredient[]
}

export interface ShoppingItem extends Ingredient {}

export interface WeekPlan extends PlanSummary {
  days: PlanDay[]
  shoppingList: ShoppingItem[]
}

export interface PlanInput {
  startDate: string
  entries: PlanEntryInput[]
  version?: number
}

export interface ApiError {
  code: string
  message: string
  fields: Record<string, string>
}
