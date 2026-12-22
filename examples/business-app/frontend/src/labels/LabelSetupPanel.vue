<script setup lang="ts">
import { computed, type PropType } from 'vue';
import type { LabelSetup } from '../api/types.js';
import type { SetupAction } from './use-labels.js';

/**
 * ラベルの設定：帳票定義・割り当てのマスタ・データ項目。どれもサーバのもので、画面は見せるだけ。
 * 得意先を足すときは、帳票定義のファイルとマスタの行（と、必要なら派生項目）を足すだけで、
 * 業務の処理（コード）は変えない。その流れを、下のボタンで試せる。
 */
const props = defineProps({
  setup: { type: Object as PropType<LabelSetup>, required: true },
  /** 設定を変える操作の応答を待っているか。待つあいだは、どの操作も押せなくする（2回送らないため）。 */
  isChanging: { type: Boolean, default: false },
});

const emit = defineEmits<{ change: [action: SetupAction] }>();

const STAGES: Readonly<Record<LabelSetup['stage'], string>> = {
  INITIAL: '最初の設定',
  CUSTOMER_E_ADDED: '得意先 E のラベルを足した',
  BROKEN_ADDED: '誤りのある帳票定義を置いた（読み直しは断られ、前の設定のまま）',
};

const conditionOf = (row: LabelSetup['assignments'][number]): string =>
  [
    row.customer === '*' ? 'すべての得意先' : `得意先 ${row.customer}`,
    row.shipTo ? `納入先 ${row.shipTo}` : '',
    row.itemCategory ? `区分 ${row.itemCategory}` : '',
    row.validFrom || row.validTo ? `${row.validFrom ?? ''}〜${row.validTo ?? ''}` : '',
  ]
    .filter((part) => part !== '')
    .join('・');

const errors = computed(() => props.setup.problems.filter((problem) => problem.error));
const warnings = computed(() => props.setup.problems.filter((problem) => !problem.error));
</script>

<template>
  <section class="setup-panel">
    <div class="setup-panel__actions">
      <span>今の設定：{{ STAGES[setup.stage] }}</span>
      <span class="toolbar__spacer"></span>
      <button
        type="button"
        :disabled="isChanging || setup.stage !== 'INITIAL'"
        @click="emit('change', 'customer-e')"
      >
        得意先 E のラベルを足す（ファイルとマスタだけ）
      </button>
      <button
        type="button"
        :disabled="isChanging || setup.stage !== 'CUSTOMER_E_ADDED'"
        @click="emit('change', 'broken')"
      >
        誤りのある帳票定義を置く
      </button>
      <button
        type="button"
        class="button--quiet"
        :disabled="isChanging"
        @click="emit('change', 'reset')"
      >
        元に戻す
      </button>
    </div>

    <div v-if="setup.problems.length > 0" class="setup-panel__problems">
      <p v-if="setup.lastReloadRefused" class="load-error">
        読み直しを断りました。前の設定のまま、ラベルを発行し続けます。
      </p>
      <ul>
        <li v-for="(problem, index) in [...errors, ...warnings]" :key="index">
          <strong>{{ problem.error ? 'エラー' : '警告' }}</strong> {{ problem.where }}：{{
            problem.message
          }}
        </li>
      </ul>
    </div>

    <h3>割り当てのマスタ（どの出荷にどのラベルを貼るか。本番ではデータベースの表）</h3>
    <table class="data-table">
      <thead>
        <tr>
          <th>行</th>
          <th>条件</th>
          <th>帳票</th>
          <th>版</th>
          <th>プリンタ</th>
          <th>メモ</th>
        </tr>
      </thead>
      <tbody>
        <tr v-for="row in setup.assignments" :key="row.row">
          <td>{{ row.row }}</td>
          <td>{{ conditionOf(row) }}</td>
          <td>{{ row.form }}</td>
          <td>{{ row.version ?? '最新' }}</td>
          <td>{{ row.printer }}</td>
          <td>{{ row.note }}</td>
        </tr>
      </tbody>
    </table>

    <h3>帳票定義（samples/labels。ファイルを足すだけで使える）</h3>
    <ul class="chips">
      <li v-for="form in setup.forms" :key="`${form.id}-${form.version}`" class="chip">
        {{ form.title }}（{{ form.id }} 第{{ form.version }}版）
      </li>
    </ul>

    <details>
      <summary>
        データ項目（帳票定義の inputs に書ける項目）{{
          setup.valueItems.length + setup.listItems.length + setup.derivedItems.length
        }}
        件
      </summary>
      <table class="data-table">
        <thead>
          <tr>
            <th>項目</th>
            <th>型</th>
            <th>説明</th>
          </tr>
        </thead>
        <tbody>
          <tr
            v-for="item in [...setup.valueItems, ...setup.listItems, ...setup.derivedItems]"
            :key="item.key"
          >
            <td>
              <code>{{ item.key }}</code>
            </td>
            <td>{{ item.type }}</td>
            <td>{{ item.description }}</td>
          </tr>
        </tbody>
      </table>
    </details>
  </section>
</template>
