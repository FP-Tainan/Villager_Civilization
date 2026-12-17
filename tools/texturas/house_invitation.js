// Desenha a textura do Convite de Residência (16x16): uma carta dobrada com um lacre.
// Uso: node tools/texturas/house_invitation.js
const { escreve } = require('./png');

const CORES = {
  'b': [0x8a, 0x74, 0x52], // borda do papel
  'p': [0xf1, 0xe6, 0xc8], // papel
  's': [0xd9, 0xcb, 0xa6], // sombra da dobra
  'l': [0xc0, 0x3a, 0x2b], // lacre
  'c': [0x8e, 0x24, 0x1b], // sombra do lacre
};

escreve('item', 'house_invitation', CORES, [
  '                ',
  '                ',
  ' bbbbbbbbbbbbbb ',
  ' bsppppppppppsb ',
  ' bpsppppppppspb ',
  ' bppsppppppsppb ',
  ' bpppsppppspppb ',
  ' bppppsllsppppb ',
  ' bpppplllcppppb ',
  ' bpppplllcppppb ',
  ' bppppscccppppb ',
  ' bpppsppppspppb ',
  ' bppsppppppsppb ',
  ' bbbbbbbbbbbbbb ',
  '                ',
  '                ',
]);
