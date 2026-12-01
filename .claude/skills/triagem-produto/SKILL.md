---
name: triagem-produto
description: Usar quando o usuário da PyroSim trouxer uma ideia de produto, um cliente, um edital ou um pedido de texto de venda ou proposta, ou perguntar o que caberia oferecer (governo, concessionária, ensino), antes de pôr a ideia no roteiro ou de escrever qualquer coisa para fora.
---

# Triagem de uma ideia de produto da PyroSim

O `CLAUDE.md` prevalece. **A técnica elimina; o mercado só ordena o que passou.** A skill recomenda: o README, o
`PyroSim.md` e o Diário só mudam quando o usuário escolher.

## Antes de começar

- Só leitura: sem build, teste, rodada nem download. Número que ninguém mediu vira "falta medir", nunca "passa".
- Leia nesta ordem:
  1. o README (Status e Roadmap);
  2. os `docs/fase-N.md` das fases que a ideia usa;
  3. o código das classes de que ela depende;
  4. as notas de mercado em `~/Documents/Obsidian Vault/PyroSim/` (`Governo - o que precisam`, `Produto - *`);
  5. a ficha anterior da mesma ideia, se houver.
- Web só para a afirmação que decide a triagem e está sem fonte, com URL. A ficha diz quanto pesquisou.
- Ideia vaga: uma pergunta antes da ficha.
- **Legendas:**
  - mercado: ✔ (texto oficial conferido), [C] (fonte lida), [imp] (imprensa), [I] (inferência), [N] (não achado);
  - técnica: [código], [doc], [conta], [estimativa], [hipótese].

## 1. Portões técnicos: eliminatórios, nesta ordem

Cada portão tem um de três resultados, sempre com a linha de evidência:
- **passa;**
- **passa com restrição:** a promessa encolhe até onde a evidência vai;
- **não passa.**

| Portão | Pergunta | Não passa quando |
|---|---|---|
| **T1 — A promessa tem número** | Cada promessa de modelo aponta para um número de uma fase, com a base de comparação (acaso, persistência ou base ingênua) e o recorte (lugar, anos, modo, sementes)? Só vale o número da configuração que seria entregue, na mesma tarefa: reconstituir o mês com os focos observados não é prever. Número de outra configuração ou de outra tarefa vai para o T2, como contexto. Promessa que só mostra um dado, sem modelo, passa com a fonte e a divergência entre fontes, se houver | não há número, ou não há base |
| **T2 — O número sustenta o uso** | O número basta para o uso que o cliente faria? Fora do recorte medido, é hipótese | o modelo não ganha da base ingênua, ou a distância entre o medido e o uso é grande |
| **T3 — O que falta cabe em fases pequenas** | Cada peça que falta, pelo código, vira uma fase com critério de aceite verificável. Isso inclui o que o comprador exige: web, OGC, formato, LGPD | uma peça não tem critério verificável |
| **T4 — Dados e licenças** | O dado está disponível, a licença permite o uso (CC-BY-SA e ODbL pedem compartilhar igual) e a chave fica fora do repositório? Os termos da plataforma que entrega o dado (Earth Engine, Open-Meteo) permitem o uso comercial? Termo que ninguém leu conta como não conferido | um dado indispensável falta, ou a licença ou os termos proíbem |

Pare no primeiro "não passa", mas anote o que já sabe dos outros portões.

## 2. Mercado: só ordena, e só quem passou

| Critério | Pergunta |
|---|---|
| **M1** | Quem pede, por escrito: lei, termo de referência, edital ou pedido do cliente |
| **M2** | Quem compra, e com que dinheiro |
| **M3** | Por qual via (dispensa com o limite do ano, CPSI, encomenda, fomento, contrato privado) e com que prazo |
| **M4** | O que já existe, e o que a ideia faz de diferente |
| **M5** | A urgência: prazo legal ou do comprador |
| **M6** | O que exige de nós: CNPJ, SICAF, responsável técnico. O que não foi confirmado é dito |

- **A ideia do usuário não é pedido do comprador.** Sem documento do comprador, o M1 é [I] ou [N], e nada na ficha diz
  "pedido de <órgão>".
- **A ordem, fixada antes de olhar as ideias:**
  1. pedido escrito (✔ ou [C]) e via clara;
  2. depois, a urgência;
  3. no empate, menos fases no T3.

## 3. Veredito

| Veredito | Quando | Diz |
|---|---|---|
| **Entra** | passou nos portões, e o M1 e o M3 têm evidência | a posição sugerida (o padrão é o fim da fila) e o que empurraria |
| **Espera** | falta uma peça verificável (T3), um dado ou um termo conferido (T4); ou caiu no T1 e a medida que falta cabe numa fase pequena, com dado que já temos | o que medir ou conseguir, e onde |
| **P&D** | caiu no T2; ou a medida que falta pede dado, parceiro ou dinheiro que não temos | o que a pesquisa teria que provar, com qual medida, e por qual via |
| **Não entra** | caiu no T1 ou no T4 sem saída | o portão |

## 4. Saída

- **Uma nota `Produto - <ideia>.md` no Obsidian,** com estas partes:
  1. a ideia, com as palavras de quem pediu;
  2. a tabela de T1 a T4;
  3. o que dizer e o que não dizer;
  4. o mercado, de M1 a M6;
  5. as fases que faltariam, cada uma com o critério de aceite;
  6. o veredito;
  7. as decisões do usuário.
- **Ficha que já existe:** atualize a mesma nota, com "revista em AAAA-MM-DD: o que mudou".
- **Várias ideias:** uma ficha por ideia, e uma nota `Triagem - AAAA-MM-DD.md` com as que passaram, em ordem, e uma
  linha por ideia que caiu, com o portão.
- **No chat:** o veredito, o que ele empurraria e as decisões do usuário.

## Texto para fora: venda, proposta, edital

O texto só usa o que está em "o que dizer". Cada número leva:
- **a base na mesma frase:** "0,09 a 0,10, contra 0,02 ao acaso";
- **o recorte:** o lugar, os anos e se foi com ou sem os focos do mês;
- **a configuração em uso:** não junte modos numa faixa para pegar o melhor extremo.

Se a base ingênua ganha do modelo, o número não entra como resultado.

Com veredito **espera** ou **P&D**, o texto só sai como proposta de pesquisa. A medida que falta é a primeira etapa,
com ponto de parada se der negativo. Um edital com prazo não muda isso.

## Sinais de que a triagem escorregou

| Pensamento | Realidade |
|---|---|
| "O mercado é enorme, põe na frente" | O mercado ordena; não elimina nem fura a fila. O pedido do usuário vira uma decisão dele, registrada |
| "O edital fecha sexta" | O prazo muda a forma da proposta, não o veredito |
| "Pedido do <órgão>" | Só com documento do órgão |
| "De 0,32 a 0,47" | Qual modo, contra qual base? |
| "Ninguém faz isso" | É [I] até ter fonte |
| "Tem um número na fase N" | Ele é da configuração que seria entregue, e da mesma tarefa? |
| "A licença do dado é aberta" | E os termos da plataforma que o entrega, para uso comercial? |
