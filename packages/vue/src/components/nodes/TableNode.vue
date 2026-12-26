<script setup lang="ts">
import { fontFamilyStyle } from '../../layout/font-style.js';
import { DEFAULTS, ownValue, type TableComponent } from '@paperloom/core';
import { computed } from 'vue';
import { nodeProps, useRenderContext } from '../../injection.js';
import { mm, pt } from '../../layout/css-units.js';
import { bodyGroupsOf } from '../../layout/flow-table-rows.js';
import TableColumns from './TableColumns.vue';
import TableHead from './TableHead.vue';
import TableRows from './TableRows.vue';

const props = defineProps(nodeProps<TableComponent>());
const context = useRenderContext();

const rows = computed(() => ownValue(context.scope.lists, props.node.source) ?? []);
const groups = computed(() => bodyGroupsOf(props.node, rows.value, context.formats));
/** 行がなければグループもないので、ふつうの表と同じ形で見出しと emptyText を描く。 */
const isGrouped = computed(() => props.node.group !== undefined && rows.value.length > 0);
const bordersClass = computed(() => `pl-table--${props.node.borders ?? DEFAULTS.tableBorders}`);
/** 改ページの指定がある表では、1ページに収まらない行を誤りとして知らせる（diagnostics/table-row-height.ts）。 */
const rowHeightCheck = computed(() =>
  props.node.group !== undefined || props.node.rowBreaks !== undefined ? 'row-height' : undefined,
);

// 罫線や色は CSS 変数で渡し、セルの規則は paperloom.css にまとめる。
const tableStyle = computed(() => ({
  fontSize: pt(props.node.fontPt ?? DEFAULTS.tableFontPt),
  fontFamily: fontFamilyStyle(props.node.font),
  '--pl-table-line': `${mm(props.node.lineMm ?? DEFAULTS.lineMm)} solid ${props.node.lineColor ?? DEFAULTS.tableLineColor}`,
  '--pl-table-cell-padding': mm(props.node.cellPaddingMm ?? DEFAULTS.tableCellPaddingMm),
  '--pl-table-vertical-align': props.node.verticalAlign ?? DEFAULTS.verticalAlign,
  '--pl-table-header-fill': props.node.headerFill,
  '--pl-table-header-color': props.node.headerColor,
  '--pl-table-header-font-size':
    props.node.headerFontPt === undefined ? undefined : pt(props.node.headerFontPt),
  '--pl-table-stripe-fill': props.node.stripeFill,
}));
</script>

<template>
  <!--
    グループのある表。グループの見出しを次のページでもう一度描けるように、グループごとの表を外側の表の行に入れ、
    列の見出しは外側の表の、グループの見出しは内側の表の thead にする（Chrome は、どちらの thead もページごとに描く）。
  -->
  <table
    v-if="isGrouped"
    class="pl-table-groups"
    :style="tableStyle"
    :data-pl-path="path"
    :data-pl-check="rowHeightCheck"
  >
    <thead>
      <tr>
        <td>
          <table class="pl-table" :class="bordersClass">
            <TableColumns :node="node" />
            <TableHead :node="node" />
          </table>
        </td>
      </tr>
    </thead>
    <tbody>
      <tr
        v-for="group in groups"
        :key="group.firstRowIndex"
        :class="{
          'pl-table__page-break': group.breakBefore === 'page',
          'pl-table-groups__keep-together': group.isKeptTogether,
        }"
      >
        <td>
          <table class="pl-table pl-table--joined" :class="bordersClass">
            <TableColumns :node="node" />
            <thead v-if="group.header !== undefined">
              <tr>
                <td
                  :colspan="node.columns.length"
                  :data-pl-cell="`group-${group.firstRowIndex}`"
                  :style="group.header.style"
                >
                  {{ group.header.text }}
                </td>
              </tr>
            </thead>
            <tbody>
              <TableRows :records="group.records" :path="path" />
            </tbody>
          </table>
        </td>
      </tr>
    </tbody>
  </table>
  <table
    v-else
    class="pl-table"
    :class="bordersClass"
    :style="tableStyle"
    :data-pl-path="path"
    :data-pl-check="rowHeightCheck"
  >
    <TableColumns :node="node" />
    <TableHead :node="node" />
    <tbody>
      <TableRows
        v-for="group in groups"
        :key="group.firstRowIndex"
        :records="group.records"
        :path="path"
      />
      <tr v-if="rows.length === 0 && node.emptyText !== undefined">
        <td data-pl-cell="empty" :colspan="node.columns.length">{{ node.emptyText }}</td>
      </tr>
    </tbody>
  </table>
</template>
