// Intenção da assistente — funções puras (sem React, sem API), testáveis em Node.
// Extraído de Assistant.tsx: norm, ehPedidoReserva, detectarIntencao e
// extrairQuarto viviam lá; detectarIdioma, detectarPlano e detectarItemMenu
// vieram junto porque detectarIntencao depende deles.
import type { Lang } from './i18n';

export function norm(s: string): string {
  return s.toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g, '');
}

/** Pergunta de disponibilidade/liberação de um quarto ("quando o quarto 404
 *  vai ser liberado?", "when will room 404 be free?"), em 5 idiomas.
 *  Exige contexto de quarto (número de 3 dígitos ou quarto/room/habitacion/
 *  chambre/zimmer): "quando a chave é liberada?" NÃO casa aqui — sem quarto,
 *  a pergunta sobre a chave continua caindo no ramo 'checkin'. */
export function ehPerguntaLiberacao(texto: string): boolean {
  // 'room service' / 'serviço de quarto' não é contexto de quarto.
  const n = ` ${norm(texto).replace(/[^a-z0-9 ]/g, ' ').replace(/\s+/g, ' ')} `
    .replace(/ room service /g, ' ').replace(/ servico de quarto /g, ' ');
  const tem = (...ps: string[]) => ps.some((p) => n.includes(p));
  const temQuarto = /\b\d{3}\b/.test(n)
    || tem(' quarto ', ' room ', ' habitacion ', ' chambre ', ' zimmer ');
  if (!temQuarto) return false;
  if (tem(
    ' vai ser liberado ', ' vai ser liberada ', ' ser liberado ', ' ser liberada ',
    ' se libera ', ' queda libre ', ' sera libre ', ' sera t elle libre ',
    ' wird frei ', ' ist frei ', ' be free ', ' become free ', ' becomes free ',
    ' fica livre ', ' ficar livre ', ' desocupa ', ' desocupado ', ' desocupar ',
    ' quando libera ', ' libera o quarto ', ' libera a habitacion ', ' libera la habitacion ',
    ' livre quando ', ' quando fica livre ', ' quando fica disponivel ',
    ' disponivel a partir ', ' a partir de quando ', ' proxima data livre ',
    ' vai ficar livre ', ' vai ficar disponivel ', ' is free ', ' est libre ',
    ' esta libre ', ' esta livre ', ' libre a partir ', ' free from ', ' available from ',
    ' quando desocupa ',
  )) return true;
  // "quando ... livre/free/frei/liberado" com quarto: pergunta de liberação.
  const perguntaQuando = tem(' quando ', ' when ', ' cuando ', ' quand ', ' wann ');
  const palavraLivre = tem(' livre ', ' livres ', ' libre ', ' libres ', ' free ', ' frei ',
    ' liberado ', ' liberada ', ' liberacao ', ' desocupa ', ' desocupado ');
  return perguntaQuando && palavraLivre;
}

/** O hóspede está pedindo para a assistente FAZER a hospedagem/reserva
 *  (não só perguntar sobre ela): "reserva o 402 pra mim", "quero que você
 *  faça a hospedagem do quarto 402", "book room 402", "ich möchte das
 *  Zimmer 402 buchen". "Minha reserva" / "my booking" NÃO entram aqui —
 *  isso é ver a estadia (intenção 'estadia'). Pergunta de liberação
 *  ("quando o quarto 404 vai ser liberado?") NÃO é pedido de reserva. */
export function ehPedidoReserva(texto: string): boolean {
  if (ehPerguntaLiberacao(texto)) return false;
  const n = ` ${norm(texto).replace(/[^a-z0-9 ]/g, ' ').replace(/\s+/g, ' ')} `;
  const tem = (...ps: string[]) => ps.some((p) => n.includes(p));
  const quarto = /\b\d{3}\b/.test(n);
  if (tem(' reservar ', ' reserve ', ' book ', ' buchen ', ' reserver ')) return true;
  if (tem(' hospedagem ', ' hospedar ', ' hospedaje ', ' hebergement ', ' unterkunft ')) return true;
  if (tem(' reserva ') && (quarto || tem(' pra mim ', ' para mim ', ' for me ', ' pour moi ', ' fur mich '))) return true;
  if (quarto && tem(' quero ', ' want ', ' quiero ', ' veux ', ' mochte ', ' gostaria ', ' preciso ', ' need ', ' necesito ', ' ich will ')) return true;
  return false;
}

export function extrairQuarto(texto: string): number | null {
  const m = norm(texto).match(/\b(\d{3})\b/);
  return m ? +m[1] : null;
}

export function detectarIdioma(texto: string): Lang | null {
  const n = ` ${norm(texto)} `;
  if (/\b(ingles|english|inglaterra)\b/.test(n)) return 'en';
  if (/\b(espanhol|spanish|espanol|castelhano)\b/.test(n)) return 'es';
  if (/\b(frances|french|franca)\b/.test(n)) return 'fr';
  if (/\b(alemao|german|deutsch|alemanha)\b/.test(n)) return 'de';
  if (/\b(portugues|portuguese|portugal|brasil)\b/.test(n)) return 'pt';
  return null;
}

/** Destino que o hóspede pediu para ABRIR ("abre Minha estadia",
 *  "me leva para o painel", "mostra os planos", "open the map").
 *  Exige verbo de navegação + destino: só citar "planos" ou "painel"
 *  continua sendo pergunta de informação, não ordem de abrir. */
export type DestinoNavegacao = 'mapa' | 'estadia' | 'planos' | 'admin' | 'galeria';

export function detectarNavegacao(texto: string): DestinoNavegacao | null {
  const n = ` ${norm(texto).replace(/[^a-z0-9 ]/g, ' ').replace(/\s+/g, ' ')} `;
  const tem = (...ps: string[]) => ps.some((x) => n.includes(x));
  const verbo = tem(
    ' abre ', ' abrir ', ' abra ', ' mostra ', ' mostrar ', ' mostre ',
    ' leva ', ' levar ', ' me leva ', ' vai para ', ' ir para ', ' quero ver ',
    ' quero ir ', ' entrar no ', ' entrar na ', ' acessa ', ' acessar ',
    ' open ', ' show ', ' take me ', ' go to ', ' access ',
    ' muestra ', ' llevame ', ' lleva ',
    ' ouvre ', ' ouvrir ', ' montre ', ' montrer ',
    ' offne ', ' offnen ', ' zeig ', ' zeigen ', ' bring mich ',
  ) || /^\s*(ver|veja)\s/.test(norm(texto));
  if (!verbo) return null;
  if (tem(' minha estadia ', ' estadia ', ' minha reserva ', ' my stay ', ' mi estancia ', ' mon sejour ', ' mein aufenthalt ', ' extrato ')) return 'estadia';
  if (tem(' painel ', ' panel ', ' admin ', ' administrativo ', ' dashboard ', ' tableau ')) return 'admin';
  if (tem(' plano ', ' planos ', ' plans ', ' planes ', ' forfait ', ' forfaits ', ' tarif ', ' tarife ')) return 'planos';
  if (tem(' galeria ', ' gallery ', ' galerie ', ' fotos ', ' photos ')) return 'galeria';
  if (tem(' mapa ', ' map ', ' quartos no mapa ', ' room map ')) return 'mapa';
  return null;
}

/** Idioma em que a frase foi ESCRITA (sem seletor): pontuação por
 *  palavras típicas de pergunta/preço/disponibilidade em cada idioma.
 *  "Was kosten die Zimmer?" -> 'de'. Exige pelo menos 2 sinais e um
 *  vencedor claro; empate ou frase curta demais -> null (usa o idioma
 *  atual do site). */
export function detectarIdiomaTexto(texto: string): Lang | null {
  const palavras = new Set(norm(texto).replace(/[^a-z0-9 ]/g, ' ').split(/\s+/).filter(Boolean));
  const sinais: Record<Lang, string[]> = {
    pt: ['quanto', 'custam', 'custa', 'quartos', 'quarto', 'preco', 'precos', 'diaria', 'disponiveis', 'livres', 'noite', 'quais', 'tem', 'abre', 'minha', 'estadia', 'mostra', 'mapa', 'planos'],
    en: ['how', 'much', 'what', 'are', 'the', 'rooms', 'room', 'price', 'prices', 'cost', 'available', 'availability', 'free', 'any', 'per', 'night', 'there', 'open', 'my', 'stay', 'show', 'map', 'plans'],
    es: ['cuanto', 'cuestan', 'cuesta', 'habitaciones', 'habitacion', 'precio', 'precios', 'hay', 'disponibles', 'libres', 'noche', 'cuales', 'las', 'los', 'abre', 'mi', 'estancia', 'muestra', 'planes'],
    fr: ['combien', 'coutent', 'coute', 'chambres', 'chambre', 'prix', 'disponibles', 'libres', 'nuit', 'quelles', 'avez', 'vous', 'des', 'les', 'sont', 'ouvre', 'mon', 'sejour', 'montre', 'forfaits'],
    de: ['was', 'kosten', 'kostet', 'zimmer', 'preis', 'preise', 'wie', 'viel', 'frei', 'freie', 'verfugbar', 'gibt', 'nacht', 'welche', 'die', 'der', 'offne', 'mein', 'aufenthalt', 'zeig', 'tarife'],
  };
  let melhor: Lang | null = null;
  let melhorPontos = 0;
  let segundo = 0;
  for (const [lang, lista] of Object.entries(sinais) as [Lang, string[]][]) {
    const pontos = lista.filter((w) => palavras.has(w)).length;
    if (pontos > melhorPontos) { segundo = melhorPontos; melhorPontos = pontos; melhor = lang; }
    else if (pontos > segundo) segundo = pontos;
  }
  return melhorPontos >= 2 && melhorPontos > segundo ? melhor : null;
}

/** Plano citado na conversa ("quero o Plus", "muda para o Premium"). */
export function detectarPlano(texto: string): 'ESSENCIAL' | 'PLUS' | 'PREMIUM' | null {
  const n = ` ${norm(texto)} `;
  if (/\bpremium\b/.test(n)) return 'PREMIUM';
  if (/\bplus\b/.test(n)) return 'PLUS';
  if (/\bessencial\b/.test(n)) return 'ESSENCIAL';
  return null;
}

/** Item do cardápio citado na conversa; null quando não há item nenhum. */
export function detectarItemMenu(texto: string, itens: { item: string }[]): string | null {
  const n = norm(texto);
  for (const [re, item] of ITEM_MENU) {
    if (re.test(n) && itens.some((i) => i.item === item)) return item;
  }
  return null;
}

// Palavras do hóspede -> item exato do cardápio/serviço de quarto.
const ITEM_MENU: [RegExp, string][] = [
  [/cafe da manha|café da manhã|breakfast|desayuno|fruhstuck/, 'Café da manhã no quarto'],
  [/massagem|massage|masaje|spa/, 'Spa — massagem 50 min'],
  [/refrigerante|soda|refresco/, 'Refrigerante — frigobar'],
  [/cerveja|beer|birra|cerveza/, 'Cerveja — frigobar'],
  [/vinho|wine|vino/, 'Vinho — frigobar'],
  [/suco|jus|juice|zumo/, 'Suco — frigobar'],
  [/snack|snacks|salgadinho|petisco/, 'Snacks — frigobar'],
  [/chocolate/, 'Chocolate — frigobar'],
  [/fruta/, 'Frutas — frigobar'],
  [/agua|água|water/, 'Água — frigobar'],
];

/** Entendimento simples por palavras-chave (pt/en/es/fr/de).
 *  `itensMenu` é a lista do frigobar/cardápio (FRIGOBAR_FALLBACK no app).
 *  O ramo 'quartoLivre' é checado ANTES de 'reservar'. */
export function detectarIntencao(texto: string, itensMenu: { item: string }[]): string {
  const n = ` ${norm(texto).replace(/[^a-z0-9 ]/g, ' ')} `;
  const tem = (...ps: string[]) => ps.some((p) => n.includes(p));
  if (tem('cancelar', 'cancel', 'annuler', 'stornieren')) return 'cancelar';
  // Ações (fazer, não só perguntar) — antes das perguntas sobre o mesmo tema.
  const acaoCheck = (...frases: string[]) => frases.some((f) => n.includes(f));
  if (acaoCheck(' faz o check in ', ' faca o check in ', ' fazer o check in ', ' fazer check in ', ' check in pra mim ', ' checkin pra mim ', ' check in para mim ')) return 'fazerCheckin';
  if (acaoCheck(' faz o check out ', ' faca o check out ', ' fazer o check out ', ' fazer check out ', ' check out pra mim ', ' checkout pra mim ', ' check out para mim ')) return 'fazerCheckout';
  if (tem(' login ', ' logar ', ' entra como ', ' entrar como ', ' faz login ', ' faca login ', ' fazer login ', ' login como ', ' sign in ', ' me loga ', ' quero entrar ')) return 'login';
  if (tem(' criar conta ', ' criar uma conta ', ' cadastrar ', ' cadastro ', ' sign up ', ' quero uma conta ', ' nova conta ')) return 'criarConta';
  if ((tem(' trocar ', ' mudar ', ' assinar ', ' upgrade ') && tem(' plano ')) || tem(' quero o plano ', ' quero mudar de plano ', ' troca meu plano ', ' muda meu plano ') || (tem(' quero ') && detectarPlano(texto))) return 'trocarPlano';
  const itemMenu = detectarItemMenu(texto, itensMenu);
  if (tem(' room service ', ' servico de quarto ', ' pedir no quarto ', ' pede no quarto ') || (itemMenu && tem(' pedir ', ' quero ', ' traz ', ' me da ', ' me traz '))) return 'pedirQuarto';
  // Pedido de abrir tela ("abre Minha estadia" caía em 'horarios' pelo
  // verbo "abre"): a intenção é a do destino, para abrir direto.
  const nav = detectarNavegacao(texto);
  if (nav) return nav === 'mapa' ? 'quartos' : nav;
  const idioma = detectarIdioma(texto);
  if (idioma && (n.trim().split(' ').length <= 3 || tem(' idioma ', ' lingua ', ' language ', ' fala ', ' speak ', ' parle ', ' sprich ', ' muda ', ' troca ', ' switch '))) return 'idioma';
  if (tem(' ocupacao ', ' lotado ', ' lotacao ', ' quantos hospedes ', ' quantas pessoas ', ' hospedes tem ', ' pessoas hospedadas ', ' hotel cheio ', ' quantos hospedes tem ', ' quantas pessoas tem ', ' hospedados ', ' ocupados ')) return 'ocupacao';
  if (ehPerguntaLiberacao(texto)) return 'quartoLivre';
  if (tem(' fica livre ', ' ficar livre ', ' livre quando ', ' quando fica livre ', ' disponivel a partir ', ' a partir de quando ', ' proxima data livre ', ' quando fica disponivel ')) return 'quartoLivre';
  if (tem(' receita ', ' despesa ', ' lucro ', ' faturamento ', ' financeiro ', ' quanto o hotel ', ' caixa ')) return 'financeiro';
  if (tem(' funcionario ', ' equipe ', ' cargos ', ' papeis ', ' quem trabalha ', ' quantos funcionarios ', ' funcionarios ')) return 'equipe';
  if (tem(' cardapio ', ' menu ', ' frigobar ', ' room service ', ' servico de quarto ')) return 'servicos';
  if (tem(' experiencia ', ' atividades ', ' lazer ', ' o que fazer ', ' passeio ', ' atracoes ', ' diversao ')) return 'experiencias';
  if (tem(' painel ', ' panel ', ' admin ', ' administrativo ', ' relatorio de vendas ', ' area administrativa ', ' gestao ', ' dashboard ', ' tableau ')) return 'admin';
  if (tem(' me ajuda ', ' o que voce faz ', ' o que voce pode fazer ', ' ajuda ', ' help ', ' socorro ', ' hilfe ', ' aide ', ' ayuda ')) return 'ajuda';
  if (ehPedidoReserva(texto)) return 'reservar';
  // Preço de plano ("quanto custa o Plus?", "Was kosten die Tarife?") é planos, não diária.
  if (tem('plano', 'planos', 'forfait', 'tarif') && tem('custa', 'custam', 'quanto', 'kosten', 'kostet', 'how much', 'cost', 'cuanto', 'cuestan', 'combien', 'coutent', 'preco', 'price', 'precio', 'prix', 'preis')) return 'planos';
  if (tem('preco', 'diaria', 'price', 'rates', 'rate', 'daily', 'precio', 'prix', 'preis', 'nacht', 'nuit', 'barato', 'luxuoso', 'mais caro', 'cheapest', 'most expensive', 'most luxurious', 'mas barato', 'mas caro', 'moins cher', 'plus cher', 'billigst', 'gunstigst', 'teuerst', 'luxueuse', 'kosten', 'kostet', 'wie viel', 'how much', 'cost', 'cuanto', 'cuestan', 'cuesta', 'combien', 'coutent', 'coute', 'quanto', 'custam', 'custa', 'valor da diaria', 'valores')) return 'precos';
  if (tem('plano', 'plan', 'forfait', 'tarif', 'tarife')) return 'planos';
  if (tem('ponto', 'clube', 'club', 'fidelidade', 'punkte')) return 'clube';
  if (tem('check in', 'checkin', 'chave', 'key', 'schlussel', 'llave', 'cle')) return 'checkin';
  if (tem('pagamento', 'pagar', 'pix', 'cartao', 'payment', 'pay', 'tarjeta', 'payer', 'carte', 'zahlung', 'bezahlen')) return 'pagamento';
  if (tem('quarto', 'livre', 'livres', 'disponivel', 'disponiveis', 'vago', 'room', 'free', 'available', 'availability', 'habitacion', 'habitaciones', 'disponible', 'disponibles', 'libre', 'libres', 'chambre', 'chambres', 'zimmer', 'frei', 'freie', 'verfugbar', 'mapa', ' map ')) return 'quartos';
  if (tem('galeria', 'gallery', 'galerie', 'foto', 'photo', 'fotos')) return 'galeria';
  if (tem('cafe', 'breakfast', 'desayuno', 'petit dejeuner', 'fruhstuck', 'manha')) return 'cafe';
  if (tem('spa', 'massagem', 'massage', 'masaje')) return 'spa';
  if (tem('restaurante', 'restaurant')) return 'restaurante';
  if (tem('check out', 'checkout', 'horario', 'saida', 'abreise', 'depart', 'heure', 'uhrzeit', ' abre ', ' fecha ', ' que horas ')) return 'horarios';
  if (tem('estadia', 'extrato', 'reserva', 'minha', 'stay', 'folio', 'buchung', 'sejour', 'estancia', 'aufenthalt')) return 'estadia';
  if (tem('movimento', 'chegada', 'saidas', 'hoje', 'today', 'hoy', "aujourd'hui", 'heute', 'ankunft')) return 'movimento';
  if (tem(' ola ', ' oi ', 'bom dia', 'boa tarde', 'boa noite', 'hello', ' hi ', 'hola', 'bonjour', 'hallo')) return 'ola';
  return 'naoEntendi';
}
