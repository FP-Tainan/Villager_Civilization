// Desenha a textura do Registro de Residência (16x16): uma placa de madeira com uma casinha.
// Uso: node tools/texturas/house_register.js
const fs = require('fs');
const path = require('path');
const zlib = require('zlib');

const CORES = {
  '.': [0x6b, 0x4a, 0x2b], // moldura escura
  'm': [0xb0, 0x8a, 0x55], // madeira
  'n': [0xa0, 0x7b, 0x49], // veio da madeira
  't': [0xc8, 0x55, 0x2e], // telhado
  'p': [0xf1, 0xe6, 0xc8], // parede
  'd': [0x5a, 0x3a, 0x1e], // porta
  'j': [0xf6, 0xc8, 0x4a], // janela acesa
};

const DESENHO = [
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
  '.mmmppppppddpmm.'.replace('ddpmm', 'ddpmm'),
  '.mmmppppppddmmm.'.replace('ppddmmm', 'pddpmmm'),
  '.mnmmmmmmmmmmmm.',
  '.mmmmmmnmmmmmmm.',
  '.mmmmmmmmmmmnmm.',
  '................',
];

function png(linhas) {
  const lado = linhas.length;
  const bruto = Buffer.alloc(lado * (1 + lado * 4));
  linhas.forEach((linha, y) => {
    if (linha.length !== lado) throw new Error(`linha ${y} tem ${linha.length} pontos`);
    const base = y * (1 + lado * 4);
    bruto[base] = 0; // sem filtro
    [...linha].forEach((letra, x) => {
      const cor = CORES[letra];
      if (!cor) throw new Error(`cor desconhecida: ${letra}`);
      bruto.set([...cor, 255], base + 1 + x * 4);
    });
  });
  const pedaço = (tipo, dados) => {
    const corpo = Buffer.concat([Buffer.from(tipo, 'ascii'), dados]);
    const tamanho = Buffer.alloc(4);
    tamanho.writeUInt32BE(dados.length);
    const soma = Buffer.alloc(4);
    soma.writeUInt32BE(zlib.crc32(corpo) >>> 0);
    return Buffer.concat([tamanho, corpo, soma]);
  };
  const cabeçalho = Buffer.alloc(13);
  cabeçalho.writeUInt32BE(lado, 0);
  cabeçalho.writeUInt32BE(lado, 4);
  cabeçalho.set([8, 6, 0, 0, 0], 8); // 8 bits, RGBA
  return Buffer.concat([
    Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
    pedaço('IHDR', cabeçalho),
    pedaço('IDAT', zlib.deflateSync(bruto)),
    pedaço('IEND', Buffer.alloc(0)),
  ]);
}

const destino = path.join(__dirname, '..', '..', 'src', 'main', 'resources', 'assets', 'villagercivilization',
  'textures', 'block', 'house_register.png');
fs.mkdirSync(path.dirname(destino), { recursive: true });
fs.writeFileSync(destino, png(DESENHO));
console.log(`house_register.png: ${DESENHO.length}x${DESENHO.length}`);
