// Desenha as texturas do Marco da Vila (16x16): pedra lavrada com um brasão verde nos lados
// e uma rosa dos ventos em cima.
// Uso: node tools/texturas/village_marker.js
const { escreve } = require('./png');

const CORES = {
  '.': [0x4f, 0x4f, 0x55], // junta escura
  's': [0x8a, 0x8a, 0x90], // pedra
  'c': [0x9c, 0x9c, 0xa2], // pedra clara
  'e': [0x74, 0x74, 0x7a], // pedra escura
  'g': [0x2f, 0x9e, 0x4a], // esmeralda
  'G': [0x5f, 0xd0, 0x74], // brilho da esmeralda
  'v': [0x1d, 0x6b, 0x33], // sombra da esmeralda
  'o': [0xd9, 0xb1, 0x4a], // ouro
};

escreve('block', 'village_marker', CORES, [
  '................',
  '.cssssssssssssc.',
  '.sesssoooosssss.',
  '.sssovvvvvvosss.',
  '.ssovgggggggose.',
  '.ssovgGGggggoss.',
  '.ssovgGgggggoss.',
  '.ssovgggggggoss.',
  '.esovgggggggoss.',
  '.sssovggggvosss.',
  '.ssssovggvossss.',
  '.sssssovvosssss.',
  '.ssssssoosssses.',
  '.sssessssssssss.',
  '.cssssssssssssc.',
  '................',
]);

escreve('block', 'village_marker_top', CORES, [
  '................',
  '.cssssssssssssc.',
  '.ssssssoosssses.',
  '.sesssoggosssss.',
  '.sssssoGgosssss.',
  '.sssssoggosssss.',
  '.sooooovvooooos.',
  '.ogGggvoovggggo.',
  '.oggggvoovggGgo.',
  '.sooooovvooooos.',
  '.sssssoggosssss.',
  '.sssssogGosssss.',
  '.ssessoggosssss.',
  '.ssssssoossssss.',
  '.cssssssssssssc.',
  '................',
]);
