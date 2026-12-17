// Desenha a arte das fichas (moldura de madeira, pergaminho, placas e ícones) como sprites de GUI.
// Uso: node tools/texturas/sheet.js
// As duas ilustrações (village_scene e house_scene) não saem daqui: são recortes dos layouts do autor.
const fs = require('fs');
const path = require('path');
const zlib = require('zlib');

const DESTINO = path.join(__dirname, '..', '..', 'src', 'main', 'resources', 'assets', 'villagercivilization',
  'textures', 'gui', 'sprites', 'sheet');

const hex = (cor) => [parseInt(cor.slice(1, 3), 16), parseInt(cor.slice(3, 5), 16), parseInt(cor.slice(5, 7), 16), 255];

const C = {
  contorno: hex('#24140a'),
  madeiraEscura: hex('#3e2613'),
  madeira: hex('#5c3a1c'),
  madeiraClara: hex('#7a4f27'),
  madeiraBrilho: hex('#96673a'),
  pergaminho: hex('#ead9a9'),
  pergaminhoClaro: hex('#f3e6c0'),
  pergaminhoSombra: hex('#d6c18c'),
  pergaminhoBorda: hex('#a98a52'),
  ouro: hex('#f0c030'),
  ouroEscuro: hex('#a87818'),
};

/** Um gerador de números repetível, para o ruído sair igual a cada execução. */
function sorteio(semente) {
  let estado = semente >>> 0;
  return () => {
    estado = (estado * 1664525 + 1013904223) >>> 0;
    return estado / 4294967296;
  };
}

class Tela {
  constructor(largura, altura) {
    this.largura = largura;
    this.altura = altura;
    this.pontos = new Uint8Array(largura * altura * 4);
  }

  ponto(x, y, cor) {
    if (x < 0 || y < 0 || x >= this.largura || y >= this.altura) return;
    this.pontos.set(cor, (y * this.largura + x) * 4);
  }

  caixa(x0, y0, x1, y1, cor) {
    for (let y = y0; y < y1; y++) for (let x = x0; x < x1; x++) this.ponto(x, y, cor);
  }

  /** Só a borda de um retângulo. */
  borda(x0, y0, x1, y1, cor) {
    for (let x = x0; x < x1; x++) { this.ponto(x, y0, cor); this.ponto(x, y1 - 1, cor); }
    for (let y = y0; y < y1; y++) { this.ponto(x0, y, cor); this.ponto(x1 - 1, y, cor); }
  }

  apaga(x, y) {
    this.ponto(x, y, [0, 0, 0, 0]);
  }

  /** Tira os quatro cantos, para a peça parecer arredondada. */
  arredonda() {
    for (const [x, y] of [[0, 0], [this.largura - 1, 0], [0, this.altura - 1], [this.largura - 1, this.altura - 1]]) this.apaga(x, y);
  }

  /** Ruído leve, para a superfície não ficar chapada. */
  ruído(x0, y0, x1, y1, base, força, semente) {
    const acaso = sorteio(semente);
    for (let y = y0; y < y1; y++) {
      for (let x = x0; x < x1; x++) {
        const d = Math.round((acaso() - 0.5) * 2 * força);
        this.ponto(x, y, [base[0] + d, base[1] + d, base[2] + d, 255].map((v) => Math.max(0, Math.min(255, v))));
      }
    }
  }

  /** Veios de madeira na horizontal. */
  veios(x0, y0, x1, y1, base, semente) {
    const acaso = sorteio(semente);
    for (let y = y0; y < y1; y++) {
      const linha = Math.round((acaso() - 0.5) * 14);
      for (let x = x0; x < x1; x++) {
        const d = linha + Math.round((acaso() - 0.5) * 6);
        this.ponto(x, y, [base[0] + d, base[1] + d * 0.7, base[2] + d * 0.5, 255].map((v) => Math.max(0, Math.min(255, Math.round(v)))));
      }
    }
  }

  /** Desenha a partir de linhas de letras; ' ' e '.' ficam transparentes. */
  desenho(linhas, cores) {
    linhas.forEach((linha, y) => [...linha].forEach((letra, x) => {
      if (letra !== ' ' && letra !== '.') {
        if (!cores[letra]) throw new Error(`cor desconhecida: ${letra}`);
        this.ponto(x, y, cores[letra]);
      }
    }));
    return this;
  }

  espelhada() {
    const outra = new Tela(this.largura, this.altura);
    for (let y = 0; y < this.altura; y++) {
      for (let x = 0; x < this.largura; x++) {
        const de = (y * this.largura + x) * 4;
        outra.pontos.set(this.pontos.subarray(de, de + 4), (y * this.largura + (this.largura - 1 - x)) * 4);
      }
    }
    return outra;
  }

  png() {
    const bruto = Buffer.alloc(this.altura * (1 + this.largura * 4));
    for (let y = 0; y < this.altura; y++) {
      const base = y * (1 + this.largura * 4);
      bruto[base] = 0;
      bruto.set(this.pontos.subarray(y * this.largura * 4, (y + 1) * this.largura * 4), base + 1);
    }
    const pedaço = (tipo, dados) => {
      const corpo = Buffer.concat([Buffer.from(tipo, 'ascii'), dados]);
      const tamanho = Buffer.alloc(4);
      tamanho.writeUInt32BE(dados.length);
      const soma = Buffer.alloc(4);
      soma.writeUInt32BE(zlib.crc32(corpo) >>> 0);
      return Buffer.concat([tamanho, corpo, soma]);
    };
    const cabeçalho = Buffer.alloc(13);
    cabeçalho.writeUInt32BE(this.largura, 0);
    cabeçalho.writeUInt32BE(this.altura, 4);
    cabeçalho.set([8, 6, 0, 0, 0], 8);
    return Buffer.concat([
      Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
      pedaço('IHDR', cabeçalho), pedaço('IDAT', zlib.deflateSync(bruto)), pedaço('IEND', Buffer.alloc(0)),
    ]);
  }
}

/** Grava o sprite; com {@code borda}, ele estica em nove fatias, repetindo o miolo. */
function grava(nome, tela, borda) {
  fs.mkdirSync(DESTINO, { recursive: true });
  fs.writeFileSync(path.join(DESTINO, `${nome}.png`), tela.png());
  const meta = path.join(DESTINO, `${nome}.png.mcmeta`);
  if (borda) {
    fs.writeFileSync(meta, JSON.stringify({
      gui: { scaling: { type: 'nine_slice', width: tela.largura, height: tela.altura, border: borda } },
    }, null, 2) + '\n');
  } else if (fs.existsSync(meta)) {
    fs.unlinkSync(meta);
  }
  console.log(`sheet/${nome}.png: ${tela.largura}x${tela.altura}`);
}

// ---------------------------------------------------------------- a moldura: madeira por fora, pergaminho por dentro
{
  const t = new Tela(48, 48);
  t.ruído(0, 0, 48, 48, C.pergaminho, 5, 11);
  // As quatro travessas de madeira.
  t.veios(0, 0, 48, 7, C.madeira, 21);
  t.veios(0, 41, 48, 48, C.madeira, 22);
  t.veios(0, 0, 7, 48, C.madeira, 23);
  t.veios(41, 0, 48, 48, C.madeira, 24);
  t.borda(0, 0, 48, 48, C.contorno);
  t.borda(1, 1, 47, 47, C.madeiraBrilho);
  t.borda(5, 5, 43, 43, C.madeiraEscura);
  t.borda(6, 6, 42, 42, C.contorno);
  t.borda(7, 7, 41, 41, C.pergaminhoBorda);
  t.borda(8, 8, 40, 40, C.pergaminhoSombra);
  // Os cantos: um taco com um rebite de ouro.
  for (const [cx, cy] of [[0, 0], [39, 0], [0, 39], [39, 39]]) {
    t.caixa(cx, cy, cx + 9, cy + 9, C.madeiraClara);
    t.borda(cx, cy, cx + 9, cy + 9, C.contorno);
    t.borda(cx + 1, cy + 1, cx + 8, cy + 8, C.madeiraBrilho);
    t.caixa(cx + 3, cy + 3, cx + 6, cy + 6, C.ouroEscuro);
    t.ponto(cx + 3, cy + 3, C.ouro);
    t.ponto(cx + 4, cy + 3, C.ouro);
    t.ponto(cx + 3, cy + 4, C.ouro);
  }
  grava('frame', t, 10);
}

// ---------------------------------------------------------------- a faixa do título: tábuas escuras
{
  const t = new Tela(32, 24);
  t.veios(0, 0, 32, 24, C.madeiraEscura, 31);
  for (const y of [7, 15]) t.caixa(0, y, 32, y + 1, C.contorno);
  t.caixa(0, 0, 32, 1, C.madeira);
  t.caixa(0, 22, 32, 23, C.madeira);
  t.caixa(0, 23, 32, 24, C.contorno);
  grava('band', t, { left: 0, right: 0, top: 1, bottom: 2 });
}

// ---------------------------------------------------------------- a placa dos títulos de seção
{
  const t = new Tela(24, 13);
  t.veios(0, 0, 24, 13, C.madeira, 41);
  t.borda(0, 0, 24, 13, C.contorno);
  t.borda(1, 1, 23, 12, C.madeiraBrilho);
  t.caixa(2, 11, 22, 12, C.madeiraEscura);
  t.arredonda();
  grava('plate', t, 3);
}

// ---------------------------------------------------------------- a placa pequena, dos rótulos das necessidades
{
  const t = new Tela(16, 10);
  t.veios(0, 0, 16, 10, C.madeiraEscura, 42);
  t.borda(0, 0, 16, 10, C.contorno);
  t.caixa(1, 1, 15, 2, C.madeiraClara);
  t.arredonda();
  grava('label', t, 2);
}

// ---------------------------------------------------------------- a fita do subtítulo
{
  const t = new Tela(24, 12);
  t.ruído(0, 0, 24, 12, C.pergaminhoClaro, 3, 51);
  t.borda(0, 0, 24, 12, C.contorno);
  t.borda(1, 1, 23, 11, C.pergaminhoBorda);
  t.arredonda();
  grava('ribbon', t, 3);
}

// ---------------------------------------------------------------- a caixa de cada seção
{
  const t = new Tela(16, 16);
  t.ruído(0, 0, 16, 16, C.pergaminhoClaro, 3, 61);
  t.borda(0, 0, 16, 16, C.pergaminhoBorda);
  t.borda(1, 1, 15, 15, C.pergaminhoSombra);
  t.arredonda();
  grava('box', t, 3);
}

// ---------------------------------------------------------------- o nicho do retrato
{
  const t = new Tela(16, 16);
  t.veios(0, 0, 16, 16, hex('#4a2e18'), 71);
  for (const x of [5, 10]) t.caixa(x, 0, x + 1, 16, C.madeiraEscura);
  t.borda(0, 0, 16, 16, C.contorno);
  t.borda(1, 1, 15, 15, C.madeiraClara);
  t.borda(2, 2, 14, 14, C.contorno);
  t.arredonda();
  grava('portrait', t, 3);
}

// ---------------------------------------------------------------- o fundo da opinião
{
  const t = new Tela(16, 13);
  t.ruído(0, 0, 16, 13, hex('#cdb47a'), 3, 81);
  t.borda(0, 0, 16, 13, hex('#b39a60'));
  t.arredonda();
  grava('pill', t, 3);
}

// ---------------------------------------------------------------- o botão de fechar
for (const [nome, fundo] of [['close', C.pergaminhoClaro], ['close_hover', hex('#ffffff')]]) {
  const t = new Tela(13, 13);
  t.caixa(0, 0, 13, 13, fundo);
  t.borda(0, 0, 13, 13, C.contorno);
  t.borda(1, 1, 12, 12, C.pergaminhoBorda);
  const vermelho = hex('#c0281c');
  const sombra = hex('#7a140c');
  for (let n = 0; n < 7; n++) {
    t.ponto(3 + n, 4 + n, sombra);
    t.ponto(9 - n, 4 + n, sombra);
  }
  for (let n = 0; n < 7; n++) {
    t.ponto(3 + n, 3 + n, vermelho);
    t.ponto(4 + n, 3 + n, vermelho);
    t.ponto(9 - n, 3 + n, vermelho);
    t.ponto(8 - n, 3 + n, vermelho);
  }
  grava(nome, t, null);
}

// ---------------------------------------------------------------- a barra de rolagem
{
  const trilho = new Tela(6, 12);
  trilho.caixa(0, 0, 6, 12, hex('#bfa873'));
  trilho.borda(0, 0, 6, 12, C.pergaminhoBorda);
  grava('scroll_track', trilho, 2);
  const pega = new Tela(6, 8);
  pega.caixa(0, 0, 6, 8, C.madeiraClara);
  pega.borda(0, 0, 6, 8, C.contorno);
  pega.caixa(1, 1, 5, 2, C.madeiraBrilho);
  grava('scroll_thumb', pega, 2);
}

// ---------------------------------------------------------------- o rebaixo das barras
{
  const t = new Tela(12, 9);
  t.caixa(0, 0, 12, 9, hex('#2c1d10'));
  t.borda(0, 0, 12, 9, C.contorno);
  t.borda(1, 1, 11, 8, hex('#4a3420'));
  grava('bar', t, 2);
}

// ---------------------------------------------------------------- os ícones
const AMARELO = { o: hex('#7a5208'), y: hex('#f8cf3a'), h: hex('#fde98a'), k: hex('#4a3008') };
const VAZIO = { o: hex('#8d7b58'), y: hex('#cfc09a'), h: hex('#d9cba8'), k: hex('#9c8a66') };

const SORRISO = [
  '..ooooo..',
  '.ohhyyyo.',
  'ohyyyyyyo',
  'oyykykyyo',
  'oyykykyyo',
  'oyyyyyyyo',
  'oykyyykyo',
  '.oykkkyo.',
  '..ooooo..',
];
grava('smile_full', new Tela(9, 9).desenho(SORRISO, AMARELO), null);
grava('smile_empty', new Tela(9, 9).desenho(SORRISO, VAZIO), null);

const RAIO = [
  '....oooo.',
  '...ohyo..',
  '..ohyo...',
  '.ohyoooo.',
  '.oyyyyyo.',
  '.ooooyo..',
  '...oyo...',
  '..oyo....',
  '..oo.....',
];
grava('bolt_full', new Tela(9, 9).desenho(RAIO, AMARELO), null);
grava('bolt_empty', new Tela(9, 9).desenho(RAIO, VAZIO), null);

grava('eye', new Tela(11, 7).desenho([
  '...ooooo...',
  '.oowwbwwoo.',
  'owwwbkbwwwo',
  'owwwbkbwwwo',
  '.oowwbwwoo.',
  '...ooooo...',
  '...........',
], { o: C.contorno, w: hex('#ffffff'), b: hex('#3f7fc4'), k: hex('#16243a') }), null);

const TRIGO = new Tela(11, 14).desenho([
  '........g..',
  '.......gG..',
  '...g..gG...',
  '..gG.gG....',
  '..gG.g..g..',
  '...gGg.gG..',
  '.g..g.gG...',
  'gG..gGG....',
  'gG.gG......',
  '.gGg.......',
  '..gG.......',
  '...G.......',
  '...GG......',
  '....GG.....',
], { g: C.ouro, G: C.ouroEscuro });
grava('laurel_left', TRIGO, null);
grava('laurel_right', TRIGO.espelhada(), null);

grava('star', new Tela(5, 5).desenho([
  '..g..',
  '.gGg.',
  'gGGGg',
  '.gGg.',
  '..g..',
], { g: C.ouro, G: C.ouroEscuro }), null);

grava('check', new Tela(9, 8).desenho([
  '.......oo',
  '......ogo',
  '.....oggo',
  'oo..oggo.',
  'ogooggo..',
  'oggggo...',
  '.oggo....',
  '..oo.....',
], { o: hex('#1d4d12'), g: hex('#4fc530') }), null);

grava('cross', new Tela(8, 8).desenho([
  'oo....oo',
  'oro..oro',
  '.orooro.',
  '..orro..',
  '..orro..',
  '.orooro.',
  'oro..oro',
  'oo....oo',
], { o: hex('#5c0f08'), r: hex('#e0362a') }), null);
