// Desenha a textura do Porto (16x16): tábuas de cais com uma âncora.
// Uso: node tools/texturas/port.js
const { escreve } = require('./png');

const CORES = {
  '.': [0x3d, 0x2a, 0x18], // borda escura
  'm': [0x7a, 0x55, 0x30], // madeira
  'n': [0x8c, 0x64, 0x3a], // madeira clara
  'k': [0x5e, 0x40, 0x24], // fresta
  'a': [0x3a, 0x40, 0x48], // ferro da âncora
  'b': [0x6f, 0x7a, 0x86], // brilho do ferro
  'w': [0x3f, 0x76, 0xb8], // água
  'v': [0x6c, 0xa4, 0xd8], // crista da onda
  'c': [0xd9, 0xc7, 0x9a], // corda
};

escreve('block', 'port', CORES, [
  '................',
  '.mnnmnnmmnnmnnm.',
  '.mnnmnbabnnmnnm.',
  '.mnnmnacanmmnnm.',
  '.kkkkkbabkkkkkk.',
  '.mnnmnnanmnmnnm.',
  '.mnnmaaaaamnnnm.',
  '.mnnmnnanmnmnnm.',
  '.kkkkkkakkkkkkk.',
  '.mnamnnanmnnanm.',
  '.mnaamnanmnaanm.',
  '.mnnaabababannm.',
  '.kkkkaaaaaakkkk.',
  '.vwwvvwwvwwvvww.',
  '.wwvwwwvvwwwvwv.',
  '................',
]);
