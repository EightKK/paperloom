import type { FormData, FormDefinition } from '@paperloom/core';
import { computed, nextTick, type ComputedRef } from 'vue';
import type { AssetResolver } from '../injection.js';

/** 変わったら描き直す入力（PaperloomDocument の props のうち、印字位置の補正を除いたもの）。 */
export interface DrawInputs {
  readonly definition: FormDefinition;
  readonly records: readonly FormData[];
  readonly fontFamily: string;
  readonly labelSkip: number;
  readonly resolveAsset?: AssetResolver | undefined;
}

export interface DrawInputsGuard {
  /** 画像の相対パスを URL にする関数。渡された関数の結果を覚えておく。 */
  readonly assetResolver: ComputedRef<AssetResolver>;
  /** 描画の完了を通知する。通知を受けた親の描き直しが終わるまでを、見分ける期間とする。 */
  notify(send: () => void): Promise<void>;
  /** 今の入力の変化が、通知を受けた親の描き直しで参照だけが変わったものか。 */
  isEchoOfNotification(): boolean;
}

/**
 * 描画の完了の通知（rendered）が、次の描き直しの原因にならないようにする。
 *
 * 親がテンプレートに配列や関数を直接書くと（:records="[{ values }]" など）、親が描き直すたびに参照が変わる。
 * 通知の結果を親の状態に入れるとそれだけで親が描き直すので、参照の変化をそのまま入力の変化とみなすと、
 * 通知と描き直しがいつまでも繰り返し、完了の印も付かない。
 *
 * 中身を比べるのは、通知を受けた親の描き直しの間だけにする。それ以外で差し替えられた印字データは、
 * 中身が前と同じでも描き直して通知する（読み込むたびに描画の完了を待つアプリを待たせたままにしないため）。
 */
export function useDrawInputs(inputs: DrawInputs): DrawInputsGuard {
  const urls = new Map<string, string | undefined>();
  let notified: { readonly content: string; readonly resolver: AssetResolver | undefined } | null =
    null;

  const assetResolver = computed<AssetResolver>(() => {
    const resolve = inputs.resolveAsset;
    return (path) => {
      const url = resolve?.(path);
      urls.set(path, url);
      return url;
    };
  });

  function contentOf(): string {
    return JSON.stringify([inputs.definition, inputs.records, inputs.fontFamily, inputs.labelSkip]);
  }

  return {
    assetResolver,
    async notify(send) {
      notified = { content: contentOf(), resolver: inputs.resolveAsset };
      try {
        send();
        await nextTick();
      } finally {
        notified = null;
      }
    },
    isEchoOfNotification() {
      if (notified === null) return false;
      const resolve = inputs.resolveAsset;
      // 関数どうしは比べられないので、描画で使った画像の URL が同じかどうかで比べる。
      const hasSameUrls =
        resolve === notified.resolver ||
        Array.from(urls).every(([path, url]) => resolve?.(path) === url);
      return hasSameUrls && contentOf() === notified.content;
    },
  };
}
