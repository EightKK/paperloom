#!/usr/bin/env node
// Paperloom の CLI の入口。
import { main } from './main.mjs';

// process.exit を使うと、出力の途中で終わることがある。
const exitCode = await main(process.argv.slice(2));
if (exitCode !== undefined) process.exitCode = exitCode;
