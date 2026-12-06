// 帳票定義の font で選べる書体（@paperloom/core の FONTS）をすべて読み込む。
// どの帳票定義を開いても、業務アプリと同じ書体・同じ折り返しで描けるようにするため。
import '@fontsource/biz-udgothic/400.css';
import '@fontsource/biz-udgothic/700.css';
import '@fontsource/biz-udmincho/400.css';
import '@fontsource/biz-udmincho/700.css';
import '@fontsource/biz-udpgothic/400.css';
import '@fontsource/biz-udpgothic/700.css';
import '@fontsource/biz-udpmincho/400.css';
import '@fontsource/biz-udpmincho/700.css';
import '@fontsource/zen-old-mincho/400.css';
import '@fontsource/zen-old-mincho/700.css';
import '@fontsource/zen-maru-gothic/400.css';
import '@fontsource/zen-maru-gothic/700.css';
import '@paperloom/vue/style.css';
import './preview.css';
import { createApp } from 'vue';
import App from './App.vue';

createApp(App).mount('#app');
