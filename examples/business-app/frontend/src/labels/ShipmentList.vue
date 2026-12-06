<script setup lang="ts">
import type { PropType } from 'vue';
import type { ShipmentSummary } from '../api/types.js';

/** 出荷の一覧。出荷ごとに、箱に貼るラベルの帳票（割り当てのマスタで決まったもの）を添える。 */
defineProps({
  shipments: { type: Array as PropType<readonly ShipmentSummary[]>, required: true },
  selected: { type: String, default: undefined },
});

const emit = defineEmits<{ select: [shipmentNo: string] }>();
</script>

<template>
  <ul class="order-list">
    <li v-for="shipment in shipments" :key="shipment.shipmentNo">
      <button
        type="button"
        class="order-card"
        :class="{ 'order-card--selected': shipment.shipmentNo === selected }"
        :aria-pressed="shipment.shipmentNo === selected"
        @click="emit('select', shipment.shipmentNo)"
      >
        <span class="order-card__top">
          <strong class="order-card__no">{{ shipment.shipmentNo }}</strong>
          <span class="order-card__meta">{{ shipment.packages }} 箱</span>
        </span>
        <span class="order-card__item">{{ shipment.customer }}</span>
        <span class="order-card__meta">{{ shipment.shipTo }}</span>
        <span v-if="shipment.error" class="load-error">{{ shipment.error }}</span>
        <span v-else class="chips">
          <span v-for="form in shipment.forms" :key="form" class="chip">{{ form }}</span>
        </span>
      </button>
    </li>
  </ul>
</template>
