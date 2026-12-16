// Conteúdo estático do site — mídia do Sistema, com os nomes-alvo do
// MEDIA-MAP.md (~/workspace/imperial-palace-sistema-zip/media/), copiada
// para public/media/. Arquivos locais; nada de Unsplash ou hotlink.
const B = import.meta.env.BASE_URL;
const M = (f: string) => `${B}media/${f}`;

export const IMG = {
  img1: M('hero.jpg'),
  img2: M('room-deluxe.jpg'),
  // img-3 do export original é a Suíte Vista Piscina (cama + terraço sobre
  // a piscina); o arquivo-alvo do MEDIA-MAP chama-se room-villa.jpg porque
  // não existe tipo "Villa" no Sistema — o conteúdo é o da Vista Piscina.
  img3: M('room-villa.jpg'),
  img4: M('room-suite.jpg'),
  img5: M('cove.jpg'),
  img6: M('gym.jpg'),
  img7: M('dining.jpg'),
  img8: M('pano-deluxe.jpg'),
  img9: M('pano-piscina.jpg'),
  img10: M('pano-imperial.jpg'),
  img11: M('pano-familia.jpg'),
  img12: M('spa.jpg'),
  img13: M('pool.jpg'),
  img14: M('galeria-restaurante.jpg'),
  img15: M('galeria-lobby.jpg'),
  img16: M('galeria-jardim.jpg'),
  familia: M('room-family.jpg'),
  offerPoster: M('oferta-poster.jpg'),
  galeriaSpa: M('galeria-spa.jpg'),
  posterPiscina: M('galeria-piscina-poster.jpg'),
  posterSpa: M('galeria-spa-poster.jpg'),
  posterQuarto: M('galeria-quarto-poster.jpg'),
  posterRestaurante: M('galeria-restaurante-poster.jpg'),
};

export const VIDEO = {
  hero: M('hero-loop.mp4'), // 20 s, hero
  resort: M('resort-loop.mp4'), // 10 s, resort
  oferta: M('oferta-ultrawide.mp4'), // 10 s, faixa de oferta
  piscina: M('galeria-piscina.mp4'), // galeria — Tour pela piscina
  spa: M('galeria-spa.mp4'), // galeria — Tour pelo spa
  suite: M('galeria-quarto.mp4'), // galeria — Tour pela Suíte Imperial
  restaurante: M('galeria-restaurante.mp4'), // galeria — Tour pelo restaurante
  // Depoimentos em vídeo (criados 2026-12-01 a pedido do Fabiano: hóspedes
  // se gravando e mostrando o hotel). NÃO são os vídeos originais do
  // Sistema (que só existem dentro do artefato ao vivo e não podem ser
  // extraídos) — são gravações novas, com os mesmos 3 hóspedes, cidades,
  // quartos e textos do carrossel. Arquivos binários: NÃO entram no push;
  // vão no ZIP de mídia (frontend/public/media/).
  depMariana: M('depoimento-mariana.mp4'), // Mariana Costa — 10 s, 9:16
  depRicardo: M('depoimento-ricardo.mp4'), // Ricardo Almeida — 10 s, 9:16
  depJuliana: M('depoimento-juliana.mp4'), // Juliana Ferreira — 10 s, 9:16
  // Pôsteres dos depoimentos (quadro do próprio vídeo, extraído a 1 s).
  // Arquivos binários: NÃO entram no push; vão no ZIP de mídia.
  depMarianaPoster: M('depoimento-mariana-poster.jpg'),
  depRicardoPoster: M('depoimento-ricardo-poster.jpg'),
  depJulianaPoster: M('depoimento-juliana-poster.jpg'),
};

export const HERO_FOTO = IMG.img1;

/** Panorâmicas 360° por tipo de quarto (spec §14.4). */
export const PANOS: Record<string, { pano: string; fallback: string; specs: string }> = {
  Standard: { pano: IMG.img8, fallback: IMG.img3, specs: 'Standard — 28 m² · 2 hóspedes' },
  Deluxe: { pano: IMG.img8, fallback: IMG.img3, specs: 'Deluxe — 32 m² · 2 hóspedes' },
  'Suíte Executiva': { pano: IMG.img9, fallback: IMG.img3, specs: 'Suíte Executiva — 45 m² · 3 hóspedes' },
  'Família': { pano: IMG.img11, fallback: IMG.img3, specs: 'Família — 56 m² · 5 hóspedes' },
  'Suíte Master': { pano: IMG.img10, fallback: IMG.img3, specs: 'Suíte Master — 68 m² · 4 hóspedes' },
  'Quarto Deluxe': { pano: IMG.img8, fallback: IMG.img3, specs: 'Quarto Deluxe — 32 m² · 2 hóspedes' },
  'Suíte Vista Piscina': { pano: IMG.img9, fallback: IMG.img3, specs: 'Suíte Vista Piscina — 45 m² · 3 hóspedes' },
  'Suíte Imperial': { pano: IMG.img10, fallback: IMG.img3, specs: 'Suíte Imperial — 68 m² · 4 hóspedes' },
  'Suíte Família': { pano: IMG.img11, fallback: IMG.img3, specs: 'Suíte Família — 56 m² · 5 hóspedes' },
};

/** Foto do card de cada tipo de quarto. */
export const FOTO_TIPO: Record<string, string> = {
  Standard: IMG.img2,
  Deluxe: IMG.img2,
  'Suíte Executiva': IMG.img3,
  'Família': IMG.familia,
  'Suíte Master': IMG.img4,
  'Quarto Deluxe': IMG.img2,
  'Suíte Vista Piscina': IMG.img3,
  'Suíte Imperial': IMG.img4,
  'Suíte Família': IMG.familia,
};

export interface Testimonial {
  nome: string;
  local: string;
  inicial: string;
  texto: string;
  video: string;
  poster: string;
}

// Depoimentos — o texto 2/3 (Ricardo Almeida) é VERBATIM do snapshot aria
// do Sistema (SISTEMA-SPEC.md §11.5). Os textos 1/3 (Mariana Costa) e 3/3
// (Juliana Ferreira) NÃO constam do snapshot (ambiguidade §34.1); foram
// extraídos do bundle do ZIP recente (old-static) como aproximação — nomes,
// cidades e quartos conferem com o Sistema, mas a redação não é verificada
// contra o Sistema. Os vídeos verticais 9:16 são gravações novas (2026-12-01),
// criadas a pedido do Fabiano porque os vídeos originais do Sistema não
// podem ser extraídos do artefato ao vivo.
export const DEPOIMENTOS: Testimonial[] = [
  {
    nome: 'Mariana Costa',
    local: 'Fortaleza · Suíte Vista Piscina',
    inicial: 'M',
    video: VIDEO.depMariana,
    poster: VIDEO.depMarianaPoster,
    texto:
      'Escolhi o quarto 402 pelo mapa, de frente para a piscina, e foi exatamente ele que me esperava. A chave no celular às 14h mudou o jogo — nem passei na recepção.',
  },
  {
    nome: 'Ricardo Almeida',
    local: 'São Paulo · Quarto Deluxe',
    inicial: 'R',
    video: VIDEO.depRicardo,
    poster: VIDEO.depRicardoPoster,
    texto:
      'O quarto é um capítulo à parte: cama enorme e macia, silêncio total pra dormir e uma vista linda logo ao acordar. Conforto de verdade, daqueles que a gente sente no primeiro minuto.',
  },
  {
    nome: 'Juliana Ferreira',
    local: 'Belo Horizonte · Suíte Imperial',
    inicial: 'J',
    video: VIDEO.depJuliana,
    poster: VIDEO.depJulianaPoster,
    texto:
      'Precisei ficar mais dois dias a trabalho e resolvi tudo no app em um minuto. Equipe atenciosa, jantar memorável e a piscina ao pôr do sol é um espetáculo.',
  },
];

export type GaleriaCat = 'todos' | 'quartos' | 'spa' | 'piscina' | 'restaurante' | 'lazer';

export interface GaleriaItem {
  foto: string;
  titulo: string;
  categoria: Exclude<GaleriaCat, 'todos'>;
  video?: string;
}

// Galeria do original (spec §24): 13 fotos + 4 vídeos. As legendas exatas
// das 13 fotos NÃO constam das referências (ambiguidade §34.4) — os títulos
// abaixo são descritivos, não verbatim do Sistema.
export const GALERIA: GaleriaItem[] = [
  { foto: IMG.img2, titulo: 'Quarto Deluxe — varanda para o jardim', categoria: 'quartos' },
  { foto: IMG.img3, titulo: 'Suíte Vista Piscina — de frente para a piscina', categoria: 'quartos' },
  { foto: IMG.img4, titulo: 'Suíte Imperial — sala de estar e piscina privativa', categoria: 'quartos' },
  { foto: IMG.familia, titulo: 'Suíte Família — dois ambientes para a família toda', categoria: 'quartos' },
  { foto: IMG.img12, titulo: 'Spa — piscina interna, velas e sala de massagem', categoria: 'spa' },
  { foto: IMG.img13, titulo: 'Piscina infinita ao pôr do sol', categoria: 'piscina' },
  { foto: IMG.img1, titulo: 'A vila sobre o penhasco, com a piscina de borda infinita', categoria: 'piscina' },
  { foto: IMG.img7, titulo: 'Restaurante Imperial — salão principal', categoria: 'restaurante' },
  { foto: IMG.img14, titulo: 'Terraço do restaurante — jantar com vista para o mar', categoria: 'restaurante' },
  { foto: IMG.img15, titulo: 'Recepção e lobby — pé-direito duplo e lustre dourado', categoria: 'lazer' },
  { foto: IMG.img6, titulo: 'Academia do hotel — esteiras e bikes', categoria: 'lazer' },
  { foto: IMG.img16, titulo: 'Jardins — caminho de pedra até a piscina', categoria: 'lazer' },
  { foto: IMG.img5, titulo: 'Praia privativa — vista aérea da enseada', categoria: 'lazer' },
];

export interface GaleriaVideo {
  video: string;
  poster: string;
  titulo: string;
  duracao: string;
}

export const GALERIA_VIDEOS: GaleriaVideo[] = [
  { video: VIDEO.piscina, poster: IMG.posterPiscina, titulo: 'Tour pela piscina', duracao: '0:10' },
  { video: VIDEO.spa, poster: IMG.posterSpa, titulo: 'Tour pelo spa', duracao: '0:10' },
  { video: VIDEO.suite, poster: IMG.posterQuarto, titulo: 'Tour pela Suíte Imperial', duracao: '0:10' },
  { video: VIDEO.restaurante, poster: IMG.posterRestaurante, titulo: 'Tour pelo restaurante', duracao: '0:10' },
];

// Experiências (SISTEMA-SPEC.md §10). A foto do card 1 é a da academia
// (gym.jpg), como na imagem 2 que o Fabiano mandou em 01/12/2026 — o
// original emparelha a foto da academia com o texto "Spa & Bem-estar".
export interface Experiencia {
  foto: string;
  tituloKey: string;
  textoKey: string;
}

export const EXPERIENCIAS: Experiencia[] = [
  { foto: IMG.img6, tituloKey: 'expCard1T', textoKey: 'expCard1S' },
  { foto: IMG.img7, tituloKey: 'expCard2T', textoKey: 'expCard2S' },
  { foto: IMG.img13, tituloKey: 'expCard3T', textoKey: 'expCard3S' },
  { foto: IMG.img4, tituloKey: 'expCard4T', textoKey: 'expCard4S' },
];

// Preços do frigobar/serviço de quarto (espelho de HotelService.FRIGOBAR;
// a lista oficial vem de GET /api/frigobar e tem prioridade).
export const FRIGOBAR_FALLBACK: { item: string; preco: number }[] = [
  { item: 'Água — frigobar', preco: 8 },
  { item: 'Refrigerante — frigobar', preco: 12 },
  { item: 'Cerveja — frigobar', preco: 18 },
  { item: 'Vinho — frigobar', preco: 95 },
  { item: 'Suco — frigobar', preco: 14 },
  { item: 'Snacks — frigobar', preco: 16 },
  { item: 'Chocolate — frigobar', preco: 15 },
  { item: 'Frutas — frigobar', preco: 24 },
  { item: 'Café da manhã no quarto', preco: 45 },
  { item: 'Spa — massagem 50 min', preco: 180 },
];

export const PLANOS = [
  {
    id: 'ESSENCIAL',
    nome: 'Essencial',
    mensalidade: 0,
    desconto: '10%',
    beneficios: ['10% de desconto nas diárias', 'Wi-Fi grátis em todo o hotel', 'Check-in online'],
  },
  {
    id: 'PLUS',
    nome: 'Plus',
    mensalidade: 49,
    desconto: '20%',
    beneficios: ['20% de desconto nas diárias', 'Café da manhã incluso', 'Late check-out até 14h', '15% off no spa e no restaurante'],
  },
  {
    id: 'PREMIUM',
    nome: 'Premium',
    mensalidade: 99,
    desconto: '30%',
    beneficios: ['30% de desconto nas diárias', 'Upgrade quando disponível', 'Transfer do aeroporto', 'Spa e café da manhã inclusos', 'Early check-in'],
  },
];
