// Desenha a textura do Quadro de Pedidos (16x16): uma moldura de madeira com papéis pregados.
// Uso: node tools/texturas/request_board.js
const { escreve } = require('./png');

const CORES = {
  '.': [0x4a, 0x32, 0x1c], // moldura escura
  'm': [0x7a, 0x55, 0x30], // moldura
  'c': [0xb9, 0x8f, 0x58], // cortiça
  'k': [0xa8, 0x7e, 0x4a], // cortiça escura
  'p': [0xf1, 0xe6, 0xc8], // papel
  's': [0xd6, 0xc8, 0xa2], // sombra do papel
  'l': [0x6b, 0x5b, 0x45], // letras
  'r': [0xc0, 0x3a, 0x2b], // percevejo vermelho
  'g': [0x2f, 0x9e, 0x4a], // percevejo verde
};

escreve('block', 'request_board', CORES, [
  '................',
  '.mmmmmmmmmmmmmm.',
  '.mckccccccckccm.',
  '.mcprppccpgpkcm.',
  '.mcpllpscppppcm.',
  '.mcpppsccpllpcm.',
  '.mkpllpccpppscm.',
  '.mcpppskcpllpcm.',
  '.mccsssccpppscm.',
  '.mcccccccsssccm.',
  '.mckpgppppcckcm.',
  '.mccpllllpscccm.',
  '.mccppppppscccm.',
  '.mcccssssssckcm.',
  '.mmmmmmmmmmmmmm.',
  '................',
]);
