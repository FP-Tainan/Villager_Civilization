// Escreve um PNG quadrado a partir de um desenho em letras e de uma tabela de cores.
// Cada cor é [r, g, b] ou [r, g, b, a]; a letra ' ' é sempre transparente.
const fs = require('fs');
const path = require('path');
const zlib = require('zlib');

function png(cores, linhas) {
  const lado = linhas.length;
  const bruto = Buffer.alloc(lado * (1 + lado * 4));
  linhas.forEach((linha, y) => {
    if (linha.length !== lado) throw new Error(`linha ${y} tem ${linha.length} pontos, e não ${lado}`);
    const base = y * (1 + lado * 4);
    bruto[base] = 0; // sem filtro
    [...linha].forEach((letra, x) => {
      const cor = letra === ' ' ? [0, 0, 0, 0] : cores[letra];
      if (!cor) throw new Error(`cor desconhecida: ${letra}`);
      bruto.set([cor[0], cor[1], cor[2], cor.length > 3 ? cor[3] : 255], base + 1 + x * 4);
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

/** Grava em assets/villagercivilization/textures/<pasta>/<nome>.png. */
function escreve(pasta, nome, cores, linhas) {
  const destino = path.join(__dirname, '..', '..', 'src', 'main', 'resources', 'assets', 'villagercivilization',
    'textures', pasta, `${nome}.png`);
  fs.mkdirSync(path.dirname(destino), { recursive: true });
  fs.writeFileSync(destino, png(cores, linhas));
  console.log(`${pasta}/${nome}.png: ${linhas.length}x${linhas.length}`);
}

module.exports = { escreve };
