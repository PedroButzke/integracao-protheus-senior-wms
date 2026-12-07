# Roteiro da apresentação: falas divididas

> Trabalho acadêmico · Grupo 1 (Karol, Luiz e Pedro) · Integração com Reuso de Software (UNIJUÍ). As mesmas falas estão nas **anotações do apresentador** de cada slide do `.pptx`.

## Divisão

| Quem | Parte | Slides | Tempo aproximado |
|---|---|---|---|
| **Luiz** | Parte 1 · Cenário | 1 a 6 | ~5 min  |
| **Karol** | Parte 2 · Estratégia | 7 a 12 | ~5 min 45 s |
| **Pedro** | Parte 3 · Demonstração | 13 a 18 | ~7 min  |
| | **Total** | 18 slides | **~17 min 45 s** (limite: 15 a 20 min) |

**Dicas:** ensaiem as passagens de vez ("passo a palavra para..."). O Pedro deixa a demo já compilada antes da aula (`./executar.sh --pausar`). Se der problema no computador, mostrem o slide 16, que já tem o log da execução.


---

## LUIZ: Parte 1 · Cenário

### Slide 1: Capa *(~0:30)*

Boa noite, professor e colegas. Nós somos o Grupo 1: eu sou o Luiz, e comigo estão a Karol e o Pedro. O nosso plano de integração é entre dois softwares reais e muito usados no Brasil: o TOTVS Protheus, que é um ERP de manufatura, e o Senior WMS, que é um sistema de gestão de armazém em nuvem.

### Slide 2: Roteiro da apresentação *(~0:30)*

Dividimos a apresentação em três partes. Eu começo com o cenário: o negócio, os sistemas, os requisitos e as restrições. A Karol apresenta a estratégia de integração, a justificativa, os padrões e o Quadro 01. E o Pedro fecha com a parte prática: a arquitetura, o passo a passo, o tratamento de falhas e uma demonstração funcionando.

### Slide 3: O negócio: AgroMetal Noroeste *(~1:00)*

Para contextualizar, criamos uma empresa fictícia, a AgroMetal Noroeste, aqui de Santa Rosa, que fabrica implementos agrícolas e vende peças de reposição. Os softwares são reais; só a empresa é inventada. A fábrica usa o Protheus há mais de dez anos e, para crescer em peças, abriu um Centro de Distribuição e contratou o Senior WMS. O problema é que os dois sistemas não conversam. Hoje as notas, as ordens de produção e os pedidos são redigitados no WMS, e as confirmações voltam por planilha. Isso causa três dores: divergência de saldo, linha de montagem parada esperando material que já está no CD, e faturamento atrasado.

### Slide 4: Sistemas envolvidos e onde estão *(~1:00)*

Os sistemas envolvidos: de um lado o TOTVS Protheus 12, instalado no servidor local da fábrica, que é o dono dos cadastros, das ordens de produção, do estoque fiscal e da nota fiscal eletrônica. Do outro, o Senior WMS, que roda em nuvem na Senior X Platform e controla a operação física do armazém: endereços, conferência com coletor, separação e expedição. Um ponto importante: o Senior WMS tem integração pronta com o ERP da própria Senior, e o Protheus tem integração pronta com o WMS da própria TOTVS. Mas entre Protheus e Senior WMS não existe conector pronto. Essa integração precisa ser construída, e esse é o nosso problema.

### Slide 5: Natureza: dados + eventos + processos *(~1:00)*

A natureza da integração é de dados, eventos e processos. Mapeamos seis fluxos: o F1 envia o cadastro de produtos; o F2 trata o recebimento de mercadorias; o F3 é o abastecimento da produção: quando o PCP libera uma ordem de produção, o CD precisa separar a matéria-prima; o F4 manda o produto acabado para armazenagem; o F5 é a expedição, que termina com o faturamento no Protheus; e o F6 é uma conciliação de saldos feita em lote, de madrugada. O F3 é o mais crítico, porque se atrasar a linha de montagem para; por isso ele é o exemplo que o Pedro vai demonstrar.

### Slide 6: Requisitos críticos e restrições *(~1:00)*

Os requisitos críticos: confiabilidade, ou seja, nenhuma mensagem pode ser perdida, mesmo com o WMS, a internet ou o Protheus fora do ar; latência de até 60 segundos nos eventos operacionais; e volume de cerca de 3 mil mensagens por dia, com picos de 600 por hora no fechamento do mês e na safra. Além disso, mensagens repetidas não podem duplicar estoque. As restrições: orçamento limitado, sem licença de plataforma comercial; uma equipe que sabe Java, mas só o básico de ADVPL; o WMS é SaaS, então só temos acesso às APIs, nunca ao banco; a TI não abre portas de entrada no servidor; e a nota fiscal só pode ser emitida pelo Protheus. Agora passo a palavra para a Karol, que vai mostrar a estratégia.

---

## KAROL: Parte 2 · Estratégia

### Slide 7: A estratégia escolhida *(~1:00)*

Obrigada, Luiz. A estratégia que escolhemos é a integração assíncrona orientada a eventos, com um message broker local e uma camada de integração no modelo Hub-and-Spoke. Em uma frase: cada sistema publica o que aconteceu, por exemplo "a OP foi liberada", numa fila durável. Um serviço de integração traduz essa mensagem e entrega para o outro sistema quando ele estiver disponível, com reprocessamento automático e tratamento de erros.

### Slide 8: Por que esta estratégia? *(~1:00)*

Por que essa estratégia? Primeiro, o problema de negócio: a fábrica e o CD não podem parar se um lado cair; com filas, a mensagem fica guardada e é entregue depois. Segundo, os sistemas estão em locais diferentes e não podemos abrir portas, então o serviço fica dentro da fábrica e só faz chamadas de saída. Terceiro, não existe conector pronto e os formatos são diferentes, então traduzimos tudo para um modelo canônico; se um dia trocarem o WMS, só o adaptador muda. E quarto, a gravação de uma OP no Protheus não pode ficar esperando uma chamada para a nuvem; por isso o Protheus só grava o evento numa tabela de saída, a outbox, na mesma transação. Além disso, o custo é baixo, porque tudo é open source e a equipe já sabe Java.

### Slide 9: Por que não as outras estratégias? *(~1:00)*

E por que não as outras estratégias? A API direta, ponto a ponto, faria a gravação da OP travar se o WMS ou a internet caíssem. Transferência de arquivos em lote é lenta demais: a separação de matéria-prima atrasaria horas; por isso mantivemos o lote só na conciliação noturna. Banco de dados compartilhado é impossível, porque o WMS é SaaS e nem temos acesso ao banco. E plataformas comerciais como TOTVS iPaaS, Azure ou Huawei ROMA resolveriam, mas estão fora do orçamento; elas ficam como evolução futura.

### Slide 10: Padrões de integração utilizados *(~1:00)*

Esses são os padrões de integração que usamos, a maioria do catálogo de Enterprise Integration Patterns. Filas ponto a ponto com entrega garantida; publish-subscribe, para que um evento possa ter mais de um interessado no futuro; transactional outbox e polling consumer, para tirar o evento do Protheus com segurança; message translator com modelo canônico; roteamento por conteúdo; adaptadores para cada sistema; idempotent receiver, para não duplicar estoque; retry com backoff e dead letter channel, para os erros; e correlation identifier, para ligar a resposta do WMS à OP de origem. O Pedro vai mostrar vários deles funcionando.

### Slide 11: Quadro 01: Plano × Estratégia *(~1:00)*

Aqui está o Quadro 01, classificando a nossa estratégia. Estilo: mensageria assíncrona como estilo principal, com RPC via API REST só nas pontas e transferência de arquivos apenas na conciliação. Solução: wrapping do Protheus, ou seja, APIs REST em TLPP que embrulham as rotinas padrão, mais um middleware orientado a mensagens em Hub-and-Spoke. Padrões: os que acabamos de ver. E plataforma: RabbitMQ e um serviço Java em Docker na própria fábrica, consumindo as APIs do Protheus e da Senior X Platform.

### Slide 12: Relação com o conteúdo do 2º bimestre *(~0:45)*

E aqui relacionamos o plano com o que vimos no segundo bimestre: os estilos de integração aparecem na escolha e no descarte das alternativas; a integração de legado aparece no wrapping do Protheus; middleware e Hub-and-Spoke na arquitetura; os padrões EIP no funcionamento; a integração híbrida entre local e nuvem no broker local com chamadas só de saída; e as plataformas de integração nas alternativas e na evolução futura. Agora o Pedro apresenta a parte prática.

---

## PEDRO: Parte 3 · Demonstração

### Slide 13: Arquitetura da solução *(~1:15)*

Valeu, Karol. Essa é a arquitetura. À esquerda, na fábrica, o Protheus: os pontos de entrada gravam os eventos na tabela outbox ZW1, e uma API REST em TLPP expõe essas pendências e recebe as confirmações. No meio, numa VM Linux com Docker, também na fábrica, fica o RabbitMQ e o serviço de integração em Java, com o adaptador do Protheus, o tradutor e o adaptador do Senior. À direita, na nuvem, o Senior WMS na Senior X Platform, acessado pela api.senior.com.br com token e client_id. Repare que todas as setas para a nuvem saem da fábrica: os retornos do WMS também são buscados por polling. Nenhuma porta de entrada é aberta.

### Slide 14: Fluxo F3 passo a passo *(~1:15)*

O passo a passo do fluxo F3. Um: o PCP libera a OP e o ponto de entrada grava o evento na outbox, na mesma transação. Dois: o adaptador busca a pendência e publica no RabbitMQ. Três: o adaptador do Senior consome a mensagem, verifica se ela já foi processada, traduz e cria a ordem de separação no WMS. Quatro: o operador separa com o coletor. Cinco: o serviço busca o retorno de separação concluída, com o mesmo ID de correlação da OP. Seis: a API do Protheus faz a transferência para o armazém de produção usando MsExecAuto da rotina padrão, e a produção começa. Tudo isso em menos de um minuto de integração, contra horas com a planilha.

### Slide 15: E quando algo dá errado? *(~1:00)*

E quando algo dá errado? Se o WMS ou a internet caírem, a mensagem fica no broker local e tenta de novo em 5 segundos, 30 segundos, 2 minutos e 10 minutos, e a fábrica continua trabalhando. Se o Protheus estiver em manutenção, os retornos acumulam na fila e são aplicados quando ele volta. Se uma mensagem chegar duplicada, o idempotent receiver descarta pelo ID. E se a mensagem for inválida, por exemplo um produto sem cadastro no WMS, ela vai para a dead letter queue e a TI recebe um alerta para corrigir e reprocessar.

### Slide 16: Demonstração: protótipo em Java *(~2:00)*

Para mostrar isso funcionando, fizemos um protótipo em Java, que está no repositório do grupo. Ele simula o Protheus, o Senior WMS e o serviço de integração, e roda quatro cenários: o fluxo normal, o WMS fora do ar com retry, uma mensagem duplicada e uma mensagem inválida indo para a fila de erros. [Executar ./executar.sh --pausar e comentar cada cenário.] No protótipo o broker é em memória, para rodar em qualquer computador, mas ele reproduz exatamente a configuração do RabbitMQ de produção, que também está no repositório.

### Slide 17: Recursos e implantação *(~0:45)*

Para implantar: uma VM com 4 vCPUs e 8 GB, software todo open source, dois desenvolvedores Java, um consultor ADVPL e os key-users de PCP e do CD. Faríamos em quatro fases, num total de cerca de 13 semanas: primeiro a infraestrutura e o cadastro de produtos; depois recebimento e abastecimento da produção; depois apontamento e expedição com faturamento; e, por fim, a conciliação, o monitoramento e a operação assistida.

### Slide 18: Conclusão *(~0:45)*

Concluindo: com uma integração assíncrona orientada a eventos, o Protheus e o Senior WMS passam a trabalhar juntos sem redigitação, sem perder mensagens e sem parar a fábrica quando um lado cai, a um custo baixo e com uma arquitetura que pode evoluir para uma plataforma em nuvem no futuro. Obrigado! Ficamos à disposição para perguntas.

---

## Perguntas prováveis (todos)

- **Por que não usar o WMS da própria TOTVS?** No cenário, a empresa já contratou o Senior WMS para o CD. Por isso a integração precisa ser construída, e esse é o problema do trabalho.
- **Por que o broker fica na fábrica e não na nuvem?** O Protheus é local e não podemos abrir portas de entrada. Com o broker local, se a internet cair, os eventos ficam guardados do lado do ERP.
- **E se o serviço de integração cair?** Os eventos ficam na outbox do Protheus e nas filas persistentes do RabbitMQ. Quando o serviço volta, continua de onde parou.
- **Como evitar estoque em dobro?** Cada mensagem tem um ID único, e o Idempotent Receiver descarta o que já foi processado.
- **Por que não iPaaS?** Pelo orçamento. A arquitetura permite migrar para Azure Service Bus, Huawei ROMA ou TOTVS iPaaS depois.
