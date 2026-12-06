<script setup lang="ts">
import { computed, type PropType } from 'vue';
import type { OrderStatus, OrderSummary } from '../api/types.js';

/** 製造指図の一覧。進み具合（完了した工程の数と現在の工程）を添える。 */
const props = defineProps({
  orders: { type: Array as PropType<readonly OrderSummary[]>, required: true },
  selected: { type: String, default: undefined },
});

const emit = defineEmits<{ select: [orderNo: string] }>();

const STATUS_LABELS: Readonly<Record<OrderStatus, string>> = {
  PLANNED: '未着手',
  RUNNING: '生産中',
  DONE: '完了',
};

const rows = computed(() =>
  props.orders.map((order) => ({
    orderNo: order.orderNo,
    itemName: order.itemName,
    itemCode: order.itemCode,
    quantity: `${order.quantity} ${order.unit}`,
    due: order.dueDate.slice(5).replace('-', '/'),
    isUrgent: order.priority === '特急',
    status: order.status,
    statusLabel: STATUS_LABELS[order.status],
    current: order.current === null ? '全工程 完了' : `${order.current.seq} ${order.current.name}`,
    completed: order.completed,
    total: order.total,
    percent: Math.round((order.completed / Math.max(order.total, 1)) * 100),
  })),
);
</script>

<template>
  <ul class="order-list">
    <li v-for="row in rows" :key="row.orderNo">
      <button
        type="button"
        class="order-card"
        :class="{ 'order-card--selected': row.orderNo === selected }"
        :aria-pressed="row.orderNo === selected"
        @click="emit('select', row.orderNo)"
      >
        <span class="order-card__top">
          <strong class="order-card__no">{{ row.orderNo }}</strong>
          <span v-if="row.isUrgent" class="badge badge--urgent">特急</span>
          <span class="badge" :class="`badge--${row.status.toLowerCase()}`">{{
            row.statusLabel
          }}</span>
        </span>
        <span class="order-card__item">{{ row.itemCode }}　{{ row.itemName }}</span>
        <span class="order-card__meta">{{ row.quantity }}・納期 {{ row.due }}</span>
        <span class="progress" role="img" :aria-label="`進捗 ${row.completed}／${row.total} 工程`">
          <span class="progress__bar" :style="{ width: `${row.percent}%` }"></span>
        </span>
        <span class="order-card__meta"
          >{{ row.completed }}／{{ row.total }} 工程　<span class="order-card__current">{{
            row.current
          }}</span></span
        >
      </button>
    </li>
  </ul>
</template>
