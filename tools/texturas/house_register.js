// Desenha a textura do Registro de Residência (16x16): uma placa de madeira com uma casinha.
// Uso: node tools/texturas/house_register.js
const { escreve } = require('./png');

const CORES = {
  '.': [0x6b, 0x4a, 0x2b], // moldura escura
  'm': [0xb0, 0x8a, 0x55], // madeira
  'n': [0xa0, 0x7b, 0x49], // veio da madeira
  't': [0xc8, 0x55, 0x2e], // telhado
  'p': [0xf1, 0xe6, 0xc8], // parede
  'd': [0x5a, 0x3a, 0x1e], // porta
  'j': [0xf6, 0xc8, 0x4a], // janela acesa
};

escreve('block', 'house_register', CORES, [
  '................',
  '.mmmmmmmmmmmmmm.',
  '.mnmmmmttmmmmnm.',
  '.mmmmmttttmmmmm.',
  '.mmmmttttttmmmm.',
  '.mmmttttttttmmm.',
  '.mmttttttttttmm.',
  '.nmmppppppppmmm.',
  '.mmmpjjppddpmmm.',
  '.mmmpjjppddpmnm.',
  '.mmmppppppddpmm.',
  '.mmmpppppddpmmm.',
  '.mnmmmmmmmmmmmm.',
  '.mmmmmmnmmmmmmm.',
  '.mmmmmmmmmmmnmm.',
  '................',
]);
