import type {
  ApiError,
  ImportDraft,
  PlanInput,
  PlanSummary,
  Recipe,
  RecipeInput,
  WeekPlan,
} from './types'

export class RequestError extends Error {
  readonly status: number
  readonly code: string
  readonly fields: Record<string, string>

  constructor(status: number, body: Partial<ApiError>) {
    super(body.message || 'Die Anfrage konnte nicht abgeschlossen werden.')
    this.name = 'RequestError'
    this.status = status
    this.code = body.code || 'REQUEST_FAILED'
    this.fields = body.fields || {}
  }
}

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  let response: Response
  try {
    response = await fetch(`/api${path}`, {
      ...init,
      headers: { 'Content-Type': 'application/json', ...init?.headers },
    })
  } catch {
    throw new RequestError(0, {
      code: 'NETWORK',
      message: 'Der Server ist nicht erreichbar. Deine Eingaben bleiben erhalten.',
    })
  }

  if (!response.ok) {
    let body: Partial<ApiError> = {}
    try {
      body = await response.json() as Partial<ApiError>
    } catch {
      // Antworten ohne JSON werden bewusst nicht als Erfolg behandelt.
    }
    throw new RequestError(response.status, body)
  }
  if (response.status === 204) return undefined as T
  return await response.json() as T
}

export const api = {
  recipes: () => request<Recipe[]>('/recipes'),
  recipe: (id: string) => request<Recipe>(`/recipes/${encodeURIComponent(id)}`),
  createRecipe: (value: RecipeInput) =>
    request<Recipe>('/recipes', { method: 'POST', body: JSON.stringify(value) }),
  updateRecipe: (id: string, value: RecipeInput) =>
    request<Recipe>(`/recipes/${encodeURIComponent(id)}`, {
      method: 'PUT',
      body: JSON.stringify(value),
    }),
  previewImport: (url: string) =>
    request<ImportDraft>('/imports/preview', {
      method: 'POST',
      body: JSON.stringify({ url }),
    }),
  plans: () => request<PlanSummary[]>('/plans'),
  plan: (id: string) => request<WeekPlan>(`/plans/${encodeURIComponent(id)}`),
  createPlan: (value: PlanInput) =>
    request<WeekPlan>('/plans', { method: 'POST', body: JSON.stringify(value) }),
  updatePlan: (id: string, value: PlanInput) =>
    request<WeekPlan>(`/plans/${encodeURIComponent(id)}`, {
      method: 'PUT',
      body: JSON.stringify(value),
    }),
}
