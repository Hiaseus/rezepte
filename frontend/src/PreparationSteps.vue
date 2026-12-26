<script setup lang="ts">
import { computed } from 'vue'

const props = defineProps<{ instructions: string }>()
const steps = computed(() => props.instructions.split(/\r\n|\r|\n/).filter((line) => line.trim()))
</script>

<template>
  <ol v-if="steps.length" class="preparation-steps" aria-label="Zubereitung">
    <li v-for="(step, index) in steps" :key="index" class="preserve-lines">{{ step }}</li>
  </ol>
  <span v-else>—</span>
</template>
