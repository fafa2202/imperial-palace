// Conteúdo estático do site — arquivos ORIGINAIS do export
// (~/workspace/imperial-palace-original-cloudflare/assets/), copiados para
// public/media/. Todas as imagens e vídeos são arquivos locais.
const B = import.meta.env.BASE_URL;
const M = (f: string) => `${B}media/${f}`;

export const IMG = {
  img1: M('img-1-55796655da.jpg'),
  img2: M('img-2-a2cae51d7a.jpg'),
  img3: M('img-3-b8f03a1726.jpg'),
  img4: M('img-4-d1dad0b7c0.jpg'),
  img5: M('img-5-5f1cb48e4a.jpg'),
  img6: M('img-6-cb5a20097b.jpg'),
  img7: M('img-7-c6e6e01050.jpg'),
  img8: M('img-8-49794f75ed.jpg'),
  img9: M('img-9-6e0eee3c11.jpg'),
  img10: M('img-10-d9b9c4f7c1.jpg'),
  img11: M('img-11-34937e6a98.jpg'),
  img12: M('img-12-b8628929c6.jpg'),
  img13: M('img-13-6106267126.jpg'),
  img14: M('img-14-c2f8025c9f.jpg'),
  img15: M('img-15-36c65e91a7.jpg'),
  img16: M('img-16-bac6126422.jpg'),
  familia: M('familia.jpg'),
  offerPoster: M('offer-poster.jpg'),
};

export const VIDEO = {
  hero: M('video-1-1925fbbac7.mp4'), // 20 s, hero
  resort: M('video-2-ff5392bd2e.mp4'), // 10 s, Experiências
  oferta: M('video-3-3440a590db.mp4'), // 10 s, faixa de oferta
  piscina: M('video-4-bf8f36e868.mp4'), // galeria — Tour pela piscina
  spa: M('video-5-ae56322d40.mp4'), // galeria — Tour pelo spa
  suite: M('video-6-dfff796a75.mp4'), // galeria — Tour pela Suíte Imperial
  restaurante: M('video-7-56d036dafa.mp4'), // galeria — Tour pelo restaurante
};

export const HERO_FOTO = IMG.img1;

/** Panorâmicas 360° por tipo de quarto (spec §14.4). */
export const PANOS: Record<string, { pano: string; fallback: string; specs: string }> = {
  Deluxe: { pano: IMG.img8, fallback: IMG.img3, specs: 'Quarto Deluxe — 32 m² · 2 hóspedes' },
  'Vista Piscina': { pano: IMG.img9, fallback: IMG.img3, specs: 'Suíte Vista Piscina — 45 m² · 3 hóspedes' },
  Imperial: { pano: IMG.img10, fallback: IMG.img3, specs: 'Suíte Imperial — 68 m² · 4 hóspedes' },
  'Suíte Família': { pano: IMG.img11, fallback: IMG.img3, specs: 'Suíte Família — 56 m² · 5 hóspedes' },
};

/** Foto do card de cada tipo de quarto. Família NÃO tem foto no card (quirk do original, spec §5). */
export const FOTO_TIPO: Record<string, string> = {
  Deluxe: IMG.img2,
  'Vista Piscina': IMG.img3,
  Imperial: IMG.img4,
  'Suíte Família': '',
};

export interface Testimonial {
  nome: string;
  local: string;
  inicial: string;
  texto: string;
}

// Depoimentos verbatim do original (spec §8.3) — SÓ TEXTO, como no original.
// Não existem vídeos de depoimento no export; nada foi inventado.
export const DEPOIMENTOS: Testimonial[] = [
  {
    nome: 'Mariana Costa',
    local: 'Fortaleza · Suíte Vista Piscina',
    inicial: 'M',
    texto:
      'Escolhi o quarto 402 pelo mapa, de frente para a piscina, e foi exatamente ele que me esperava. A chave no celular às 11h mudou o jogo — nem passei na recepção.',
  },
  {
    nome: 'Ricardo Almeida',
    local: 'São Paulo · Quarto Deluxe',
    inicial: 'R',
    texto:
      'O extrato ao vivo é genial: cada consumo aparecia na hora, sem aquela surpresa desagradável no check-out. Hotel impecável do café da manhã ao spa.',
  },
  {
    nome: 'Juliana Ferreira',
    local: 'Belo Horizonte · Suíte Imperial',
    inicial: 'J',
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

// Galeria do original (spec §14.5): 13 fotos com legendas verbatim + 4 vídeos.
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
  { video: VIDEO.piscina, poster: IMG.img13, titulo: 'Tour pela piscina', duracao: '0:10' },
  { video: VIDEO.spa, poster: IMG.img12, titulo: 'Tour pelo spa', duracao: '0:10' },
  { video: VIDEO.suite, poster: IMG.img4, titulo: 'Tour pela Suíte Imperial', duracao: '0:10' },
  { video: VIDEO.restaurante, poster: IMG.img14, titulo: 'Tour pelo restaurante', duracao: '0:10' },
];

// Experiências do original (spec §7): 4 cards com foto.
export interface Experiencia {
  foto: string;
  tituloKey: string;
  textoKey: string;
}

export const EXPERIENCIAS: Experiencia[] = [
  { foto: IMG.img6, tituloKey: 'expCard1T', textoKey: 'expCard1S' },
  { foto: IMG.img7, tituloKey: 'expCard2T', textoKey: 'expCard2S' },
  { foto: IMG.img1, tituloKey: 'expCard3T', textoKey: 'expCard3S' },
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
    beneficios: ['10% de desconto nas diárias', 'Wi-Fi premium', 'Check-in online'],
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
