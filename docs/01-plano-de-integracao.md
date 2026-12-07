---
title: "Plano de Integração de Sistemas — TOTVS Protheus × Senior WMS"
subtitle: "Integração com Reuso de Software — Atividade de Avaliação 4"
author: "Grupo 1: Karol, Luiz e Pedro — UNIJUÍ, Campus Santa Rosa"
date: "07/12/2026"
lang: pt-BR
---

> **Trabalho acadêmico.** Este plano foi elaborado para a disciplina *Integração com Reuso de Software* (UNIJUÍ). Os softwares citados — **TOTVS Protheus** e **Senior WMS (Gestão de Armazenagem | WMS, Senior X Platform)** — são produtos reais. A empresa **AgroMetal Noroeste** é **fictícia** e foi criada só para contextualizar o cenário. Números de volume e de infraestrutura são estimativas didáticas.

# 1. Cenário de Integração

## 1.1 Nome do cenário

**"Sincronização de produção, armazenagem e expedição entre ERP de manufatura local (TOTVS Protheus) e WMS em nuvem (Senior WMS)"**

Nível de integração: **entre sistemas empresariais, departamento a departamento** (Produção/PCP e Fiscal ⇄ Armazém/Logística), envolvendo também **local ⇄ nuvem** (cenário híbrido).

## 1.2 Descrição do negócio

A **AgroMetal Noroeste S.A.** (fictícia) fabrica implementos agrícolas (plantadeiras e pulverizadores) em Santa Rosa/RS e vende peças de reposição para revendas de todo o Sul.

- A fábrica usa o **TOTVS Protheus** há mais de 10 anos, instalado **no servidor local** da empresa. Nele ficam cadastros, compras, PCP (ordens de produção), estoque fiscal e faturamento (NF-e).
- Para atender o crescimento de peças de reposição, a empresa montou um **Centro de Distribuição (CD)** e contratou o **Senior WMS**, que roda **em nuvem (SaaS) na Senior X Platform**. O WMS controla endereçamento, conferência por coletor, separação e expedição.
- Hoje os dois sistemas **não conversam**. Notas de entrada, ordens de produção e pedidos são **redigitados** no WMS, e as confirmações voltam por planilha. Resultado: divergência de saldo, linha de montagem parada esperando material e atraso no faturamento.

## 1.3 Sistemas envolvidos e localização

| Sistema | Produto real | Localização | Papel na integração |
|---|---|---|---|
| ERP | **TOTVS Protheus 12** (módulos SIGACOM, SIGAPCP, SIGAEST, SIGAFAT) | **Local (on-premise)**, servidor da fábrica, banco SQL Server | Dono dos cadastros, do estoque fiscal, das OPs e da NF-e |
| WMS | **Senior WMS — Gestão de Armazenagem \| WMS** (Senior X Platform) | **Nuvem (SaaS)**, acessado via `api.senior.com.br` | Dono da operação física do armazém (endereços, conferência, separação, expedição) |
| Middleware | **RabbitMQ** + **Serviço de Integração em Java** | **Local**, VM Linux com Docker na fábrica | Camada de integração proposta neste plano |

> **Por que isso é uma integração "de verdade" e não algo pronto?** O Senior WMS tem integração **nativa** com o **ERP da própria Senior** (Gestão Empresarial | ERP), e o Protheus tem integração nativa com o **WMS da própria TOTVS**. **Não existe conector pronto Protheus ⇄ Senior WMS**: a integração precisa ser construída — que é exatamente o problema deste plano.

## 1.4 Natureza da integração

**Dados + Eventos + Processos.**

| # | Fluxo | Origem → Destino | Natureza | Gatilho no Protheus / WMS |
|---|---|---|---|---|
| F1 | Cadastro de produtos (SB1) | Protheus → WMS | Dados | Inclusão/alteração de produto |
| F2 | Recebimento de mercadorias (NF de entrada SF1/SD1) e retorno da conferência | Protheus ⇄ WMS | Evento + Processo | Classificação da NF de entrada / conferência concluída no WMS |
| F3 | Abastecimento da produção: OP liberada → separação de matéria-prima | Protheus ⇄ WMS | Evento + Processo | OP liberada (SC2/SD4) / separação concluída |
| F4 | Apontamento de produção → armazenagem do produto acabado | Protheus → WMS | Evento | Apontamento de produção (SD3) |
| F5 | Expedição: pedido liberado → separação/expedição → faturamento | Protheus ⇄ WMS | Evento + Processo | Liberação do pedido (SC9) / expedição concluída |
| F6 | Conciliação de saldos | WMS ⇄ Protheus | Dados (lote) | Batch noturno, 02h00 |

## 1.5 Objetivo da integração

1. **Eliminar a redigitação** entre ERP e WMS (zero digitação manual nos fluxos F1–F5).
2. **Não parar a linha de montagem** por falta de material que fisicamente existe no CD.
3. **Faturar no mesmo dia** em que o pedido é expedido.
4. Manter **saldo do Protheus (fiscal) e do WMS (físico) conciliados**, com divergência tratada diariamente.

## 1.6 Requisitos não-funcionais críticos

| Requisito | Meta |
|---|---|
| **Confiabilidade** | Nenhuma mensagem perdida, mesmo com WMS, internet ou Protheus fora do ar. Entrega garantida e reprocessamento automático. |
| **Latência (near real-time)** | Eventos operacionais (F2–F5) disponíveis no outro sistema em **até 60 segundos** em operação normal. |
| **Volume** | Cerca de **3.000 mensagens/dia**, com **picos de 600 mensagens/hora** (fechamento de mês e safra de vendas de peças). |
| **Disponibilidade operacional** | A fábrica e o CD **continuam trabalhando** se o outro lado cair; o atraso é absorvido pelas filas. |
| **Consistência / Idempotência** | Mensagem repetida **não pode** gerar movimentação de estoque duplicada. |
| **Rastreabilidade** | Toda mensagem com ID único, correlação com o documento de origem (OP, NF, pedido) e log consultável. |
| **Segurança / LGPD** | Tráfego só por HTTPS/TLS; tokens fora do código; enviar ao WMS apenas os dados pessoais necessários para a entrega. |

## 1.7 Restrições

- **Orçamento limitado:** não há verba para licença de iPaaS/ESB comercial no primeiro ano.
- **Skills da equipe:** TI interna com 2 desenvolvedores **Java** e conhecimento **básico de ADVPL/TLPP** (linguagens do Protheus). Sem experiência em plataformas de integração comerciais.
- **Senior WMS é SaaS:** **não há acesso ao banco de dados** do WMS; só às **APIs REST** da Senior X Platform, autenticadas por token e `client_id`.
- **Segurança de rede:** a TI **não abre portas de entrada** da internet para o servidor do Protheus; só é permitida **saída** HTTPS.
- **Customização do Protheus:** deve seguir o padrão TOTVS (pontos de entrada, APIs REST/TLPP, `MsExecAuto`), sem alterar fontes padrão, para não quebrar atualizações de release.
- **Compliance fiscal:** a **NF-e só é emitida pelo Protheus**; o WMS não pode gerar documento fiscal.

---

# 2. Estratégia de Integração

## 2.1 Estratégia escolhida

### **"Integração assíncrona orientada a eventos, com Message Broker local e camada de integração Hub-and-Spoke"**

Em uma frase: cada sistema **publica o que aconteceu** (um evento) em uma **fila durável**. Um **serviço de integração** traduz e entrega ao outro sistema **quando ele estiver disponível**, com reprocessamento automático e tratamento de erros.

## 2.2 Justificativa — POR QUE esta estratégia?

- **Problema de negócio:** a linha de montagem e o CD não podem parar se a internet, o WMS (nuvem) ou o Protheus (local) ficarem indisponíveis. Com filas, o evento **fica guardado** e é entregue depois, sem perda.
- **Necessidade técnica 1 — sistemas em locais diferentes:** o Protheus está na rede local e o WMS na nuvem. Como **não podemos abrir portas de entrada**, o serviço de integração fica **dentro da fábrica** e faz apenas **chamadas de saída**: envia para a API da Senior e **busca (polling)** as pendências do WMS.
- **Necessidade técnica 2 — sem conector pronto:** cada sistema tem seu próprio formato (o Protheus usa os campos `B1_COD`, `C2_NUM`...; o Senior usa o seu JSON). Uma camada central com **tradução para um modelo canônico** isola essas diferenças. Se um dia o WMS for trocado, só o adaptador muda.
- **Necessidade técnica 3 — transações do Protheus:** a gravação de uma NF ou de um apontamento no Protheus **não pode esperar** uma chamada HTTP para a nuvem. Por isso o Protheus só grava o evento numa **tabela de saída (outbox)**, na mesma transação, e segue o trabalho.
- **Benefício:** baixo acoplamento, tolerância a falhas, escalabilidade com picos e **custo baixo**, porque RabbitMQ e Java são open source e a equipe já domina Java.

## 2.3 POR QUE NÃO outras estratégias?

| Alternativa | Por que foi descartada |
|---|---|
| ❌ **API direta ponto a ponto (síncrona)** — o Protheus chama a API do Senior dentro do ponto de entrada | Se o WMS ou a internet caírem, **a gravação da OP ou da NF trava ou falha** no Protheus. Gera acoplamento forte e timeouts dentro da transação do ERP. |
| ❌ **Transferência de arquivos em lote (CSV/EDI via SFTP)** | Latência de horas: **a separação de matéria-prima atrasaria a produção**. Serve apenas para a conciliação noturna (F6), onde foi mantida. |
| ❌ **Banco de dados compartilhado** | O Senior WMS é **SaaS**: não há acesso ao banco. Mesmo se houvesse, quebraria o encapsulamento e as regras de negócio de cada sistema. |
| ❌ **iPaaS/ESB comercial** (TOTVS iPaaS, Azure Logic Apps + Service Bus, Huawei ROMA Connect, MuleSoft) | Tecnicamente adequados, mas **fora do orçamento** e exigiriam capacitar a equipe. Ficam registrados como **evolução futura** (ver 3.9). |

## 2.4 Padrões que vamos usar

1. **Filas de mensagens (Point-to-Point Channel + Guaranteed Delivery)** — cada fluxo tem fila própria, durável e persistente.
2. **Publish-Subscribe Channel** — eventos de negócio (ex.: "produção apontada") são publicados num *exchange* e podem ter mais de um assinante (WMS hoje; BI amanhã).
3. **Transactional Outbox + Polling Consumer** — o Protheus grava o evento na própria transação; o serviço de integração consulta essas pendências.
4. **Message Translator + Canonical Data Model** — Protheus ⇄ modelo canônico ⇄ Senior.
5. **Content-Based Router** — roteia pelo tipo de evento (`OP_LIBERADA`, `NF_ENTRADA`...).
6. **Channel Adapter / Gateway** — adaptadores isolam a API REST do Protheus e a API da Senior X Platform.
7. **Idempotent Receiver** — evita estoque duplicado quando uma mensagem é reentregue.
8. **Retry com backoff + Dead Letter Channel** — tenta de novo (5 s, 30 s, 2 min, 10 min) e, depois disso, envia à fila de erros para análise humana.
9. **Correlation Identifier** — liga a confirmação do WMS ao documento de origem do Protheus.
10. **Wrapping do legado** — APIs REST (TLPP) "embrulham" as rotinas padrão do Protheus via `MsExecAuto`, sem alterar fontes TOTVS.

---

# 3. Demonstração da Estratégia de Integração

## 3.1 Arquitetura

```
 FÁBRICA (rede local)                                                   NUVEM
┌────────────────────────────┐   ┌───────────────────────────────────┐   ┌──────────────────────┐
│ TOTVS Protheus 12          │   │ VM Linux + Docker (Integração)    │   │ Senior X Platform    │
│                            │   │                                   │   │                      │
│ Pontos de entrada ─┐       │   │  ┌──────────────┐   ┌───────────┐ │   │  Senior WMS          │
│ (NF, OP, pedido)   ▼       │   │  │ Adaptador    │   │ RabbitMQ  │ │   │  (Gestão de          │
│        Tabela OUTBOX (ZW1) │◄──┼──┤ Protheus     ├──►│ exchanges │ │   │   Armazenagem)       │
│                            │GET│  │ (polling)    │   │ filas     │ │   │                      │
│ API REST TLPP              │   │  └──────────────┘   │ DLQ       │ │   │  API REST            │
│ /integracao/v1/...         │◄──┼──┐                  └─────┬─────┘ │   │  api.senior.com.br   │
│  (MsExecAuto: MATA103,     │POST  │  ┌──────────────┐      │       │   │                      │
│   MATA261, MATA460...)     │   │  └──┤ Tradutor +   │◄─────┘       │   │                      │
└────────────────────────────┘   │     │ Roteador     ├──────────────┼──►│  (cadastros, ordens) │
                                 │     │ Adaptador    │  HTTPS saída │   │                      │
                                 │     │ Senior       │◄─────────────┼───┤  Hub de pendências   │
                                 │     └──────────────┘  polling     │   │  (retornos do WMS)   │
                                 └───────────────────────────────────┘   └──────────────────────┘
```

![Arquitetura da solução (slide 13)](img/arquitetura.png)

## 3.2 Recursos utilizados

| Recurso | Tecnologia | Função |
|---|---|---|
| APIs REST do Protheus | **TLPP / REST do TOTVS AppServer** (`/rest/api/...`), autenticação Basic/Bearer | Expor pendências da outbox e receber confirmações do WMS |
| Pontos de entrada | **ADVPL/TLPP** (ex.: `MT103FIM` no documento de entrada, `SD3250I` no apontamento de produção) | Gravar o evento na outbox na mesma transação |
| Tabela outbox | Tabela customizada **ZW1** (padrão Protheus para tabelas de usuário) | ID, tipo do evento, chave do documento, JSON, status, tentativas |
| Rotinas automáticas | **`MsExecAuto`** sobre rotinas padrão (ex.: MATA261 transferências, MATA460 documento de saída) | Executar no Protheus o que o WMS confirmou, respeitando regras fiscais |
| Message broker | **RabbitMQ** (open source), filas duráveis, *exchanges* `topic`, DLX | Guardar e distribuir mensagens com entrega garantida |
| Serviço de integração | **Java 17 + Spring Boot** em container Docker | Adaptadores, tradução, roteamento, retry, idempotência |
| APIs do WMS | **Senior X Platform** — `api.senior.com.br`, cabeçalhos `Authorization` (Bearer) e `client_id`; domínios do WMS-X como estoque, recebimento, expedição e hub de integração | Criar ordens/cadastros no WMS e consultar pendências de retorno |
| Monitoramento | Painel de gestão do RabbitMQ, logs estruturados, alerta por e-mail quando a DLQ recebe mensagem | Operação e suporte |

## 3.3 Filas e exchanges (RabbitMQ)

| Exchange / Fila | Tipo | Conteúdo |
|---|---|---|
| `protheus.eventos` | exchange *topic* | Eventos publicados a partir da outbox do Protheus (`produto.alterado`, `nf.entrada`, `op.liberada`, `producao.apontada`, `pedido.liberado`) |
| `wms.eventos` | exchange *topic* | Retornos do WMS (`conferencia.concluida`, `separacao.concluida`, `expedicao.concluida`) |
| `q.protheus-para-wms` | fila durável | Assina `protheus.eventos` → consumida pelo Adaptador Senior |
| `q.wms-para-protheus` | fila durável | Assina `wms.eventos` → consumida pelo Adaptador Protheus |
| `q.retry.*` | filas com TTL (5 s, 30 s, 2 min, 10 min) | Esperas do retry com backoff; ao expirar, a mensagem volta à fila original |
| `q.erros` (DLQ) | fila durável | Mensagens que esgotaram as tentativas ou são inválidas: análise humana |

A configuração real está em [`demo/infra/rabbitmq`](../demo/infra/rabbitmq).

## 3.4 Mensagem canônica (exemplo do fluxo F3)

```json
{
  "idMensagem": "7f3c9a2e-5b1d-4c8e-9f11-2a6d0e4b8c71",
  "tipoEvento": "OP_LIBERADA",
  "origem": "PROTHEUS",
  "dataHora": "2026-12-07T08:15:02-03:00",
  "idCorrelacao": "OP-000123-01-001",
  "empresaFilial": "01,0101",
  "dados": {
    "numeroOp": "00012301001",
    "produtoAcabado": "PLT-9000",
    "quantidade": 5,
    "armazemDestino": "PR",
    "itens": [
      { "produto": "CHAPA-AC-3MM", "quantidade": 40, "unidade": "UN", "lote": null },
      { "produto": "PARAF-M12",    "quantidade": 300, "unidade": "UN", "lote": null }
    ]
  }
}
```

## 3.5 Funcionamento passo a passo — Fluxo F3 (OP liberada → separação no CD)

1. O PCP **libera a OP** no Protheus. O ponto de entrada grava na tabela **ZW1** um registro `OP_LIBERADA` com o JSON dos empenhos, **na mesma transação**: se a OP não gravar, o evento também não existe.
2. A cada 10 s, o **Adaptador Protheus** consulta `GET /rest/api/integracao/v1/pendencias` (*Polling Consumer*), publica cada evento no exchange `protheus.eventos` e confirma ao Protheus que o evento foi enviado.
3. O RabbitMQ entrega a mensagem à fila `q.protheus-para-wms` (**persistente**: sobrevive a reinício).
4. O **Adaptador Senior** consome a mensagem, verifica se o `idMensagem` **já foi processado** (*Idempotent Receiver*), **traduz** do modelo canônico para o JSON da API do Senior (*Message Translator*) e cria a **ordem de separação** no WMS via HTTPS.
5. **Se o WMS ou a internet estiverem fora:** a mensagem vai para `q.retry` e tenta de novo em 5 s, 30 s, 2 min e 10 min. A fábrica **continua trabalhando** normalmente.
6. **Se a mensagem for inválida** (ex.: produto não cadastrado no WMS) ou esgotar as tentativas: vai para **`q.erros`**, a TI recebe um alerta e reprocessa depois da correção.
7. No CD, o operador **separa o material com o coletor**. O WMS registra uma **pendência de retorno** "separação concluída".
8. O Adaptador Senior **busca as pendências** no WMS (saída HTTPS, sem porta aberta) e publica `separacao.concluida` em `wms.eventos`, com o mesmo `idCorrelacao` da OP (*Correlation Identifier*).
9. O **Adaptador Protheus** consome e chama `POST /rest/api/integracao/v1/separacoes`. A API TLPP executa a **transferência para o armazém de processo** via `MsExecAuto` (MATA261), respeitando as regras do Protheus.
10. A OP fica com material disponível e a **produção começa**: ciclo fechado em menos de 1 minuto de integração, contra horas pela planilha.

Os fluxos F1, F2, F4 e F5 seguem o mesmo mecanismo, mudando apenas o tipo de evento e a API de destino. No **F5**, a confirmação de expedição (volumes e peso) dispara no Protheus a geração do **documento de saída e da NF-e** (MATA460), mantendo a emissão fiscal **exclusivamente no ERP**.

## 3.6 Tratamento de falhas

| Situação | O que acontece | Resultado para o negócio |
|---|---|---|
| WMS (nuvem) fora do ar | Retry com backoff; mensagens acumulam nas filas | Fábrica segue; ao voltar, o WMS recebe tudo em ordem |
| Internet da fábrica caiu | Igual ao anterior: o broker é local e guarda tudo | Nenhuma perda |
| Protheus fora (manutenção) | Retornos do WMS acumulam em `q.wms-para-protheus` | CD segue operando; o Protheus atualiza ao voltar |
| Serviço de integração reiniciou | A outbox mantém o que não foi enviado; as filas são persistentes | Retoma de onde parou |
| Mensagem duplicada (reentrega) | O *Idempotent Receiver* descarta pelo `idMensagem` | Sem movimentação em dobro |
| Mensagem inválida | Vai direto para a DLQ `q.erros` com o motivo; alerta à TI | Erro visível e reprocessável |

## 3.7 Conciliação noturna (F6)

Às 02h00 o serviço extrai o saldo por produto do Protheus (SB2) e do WMS, compara os dois e gera um **relatório de divergências** (CSV + e-mail). Aqui o estilo **transferência de arquivos/lote** é adequado: não há urgência e o volume é grande.

## 3.8 Recursos, custos e implantação (estimativa didática)

- **Infraestrutura:** 1 VM Linux (4 vCPU, 8 GB RAM) no servidor da fábrica, com Docker (RabbitMQ + serviço Java). Software 100% open source.
- **Pessoas:** 2 devs Java (serviço de integração) + 1 consultor ADVPL/TLPP (pontos de entrada e APIs no Protheus) + key-users de PCP e CD para homologação.
- **Fases:**

| Fase | Entrega | Duração estimada |
|---|---|---|
| 1 | Infra (VM, RabbitMQ), outbox no Protheus, F1 (produtos) | 3 semanas |
| 2 | F2 (recebimento) e F3 (abastecimento da produção) | 4 semanas |
| 3 | F4 (apontamento) e F5 (expedição + faturamento) | 4 semanas |
| 4 | F6 (conciliação), monitoramento, alertas, operação assistida | 2 semanas |

## 3.9 Evolução futura

Se o volume crescer ou surgirem novas integrações (e-commerce de peças, transportadoras), a mesma arquitetura permite migrar o broker para **Azure Service Bus** ou **Huawei ROMA Connect**, ou adotar o **TOTVS iPaaS**, mantendo o modelo canônico e os adaptadores.

## 3.10 Protótipo funcional

O diretório [`demo/`](../demo) tem um **protótipo executável em Java** (sem dependências externas) que simula Protheus, Senior WMS e o serviço de integração e demonstra ao vivo:

- o fluxo normal (OP → separação → confirmação);
- o **WMS fora do ar** com as mensagens aguardando e entregues no retry;
- a **mensagem duplicada** descartada;
- a **mensagem inválida** indo para a fila de erros (DLQ).

> No protótipo, o broker é uma implementação **em memória** que reproduz a semântica usada no RabbitMQ (ack/nack, retry com atraso e DLQ), para a demonstração rodar em qualquer computador só com Java. Em produção, o broker é o RabbitMQ configurado em `demo/infra/rabbitmq`.

---

# 4. Quadro 01 — Plano de Integração × Estratégia de Integração

| Classificação | Neste plano |
|---|---|
| **Estilos de Integração** | **Mensageria assíncrona** (estilo principal) entre local e nuvem. **RPC/API REST** só nas pontas, para cada adaptador falar com seu sistema. **Transferência de arquivos (lote)** apenas na conciliação noturna (F6). |
| **Soluções de Integração** | **Wrapping do Protheus** (APIs REST TLPP sobre rotinas padrão via `MsExecAuto`) + **Middleware orientado a mensagens** em topologia **Hub-and-Spoke** (serviço de integração central com adaptadores), com **coreografia por eventos** entre os sistemas. |
| **Padrões de Integração** | Message Queue / Point-to-Point, Publish-Subscribe, Guaranteed Delivery, **Transactional Outbox**, Polling Consumer, Message Translator + **Canonical Data Model**, Content-Based Router, Channel Adapter/Gateway, **Idempotent Receiver**, Retry com backoff, **Dead Letter Channel**, Correlation Identifier. |
| **Plataforma** | **RabbitMQ + Serviço Java (Spring Boot) em Docker, on-premise**, consumindo as APIs REST do **TOTVS Protheus (AppServer)** e da **Senior X Platform**. Alternativas avaliadas: Azure Service Bus + Logic Apps, Huawei ROMA Connect, TOTVS iPaaS. |

## 4.1 Relação com o conteúdo do 2º bimestre

| Conteúdo visto em aula | Onde aparece no plano |
|---|---|
| Estilos de integração (arquivos, banco compartilhado, RPC, mensageria) | Seção 2.3 (comparação e descarte) e Quadro 01 (escolha de mensageria + uso pontual de RPC e arquivos) |
| Integração de sistemas legados / wrapping | APIs TLPP que embrulham as rotinas padrão do Protheus (3.2 e 3.5) |
| Middleware, Hub-and-Spoke e ESB | Serviço de integração central com adaptadores (3.1) |
| Padrões de integração empresarial (EIP) | Seção 2.4 e funcionamento passo a passo (3.5 e 3.6) |
| Integração híbrida nuvem ⇄ local | Broker local + chamadas só de saída para a Senior X Platform (2.2 e 3.1) |
| Plataformas de integração (Azure, Huawei ROMA, iPaaS) | Seções 2.3 e 3.9 (alternativas e evolução futura) |

---

# Referências

- TOTVS. *REST ADVPL / REST com ERP Microsiga Protheus.* TDN — TOTVS Developer Network. <https://tdn.totvs.com/display/framework/REST+ADVPL>
- TOTVS. *Regras de negócio e processos de integração entre ERP Protheus e WMS SaaS.* TDN.
- SENIOR SISTEMAS. *Integração Gestão Empresarial | ERP x Gestão de Armazenagem | WMS.* Portal de Documentação Senior. <https://documentacao.senior.com.br>
- SENIOR SISTEMAS. *API de Integração ERP Senior x WMS Senior.* Portal de Documentação Senior.
- SENIOR SISTEMAS. *APIs Senior X — WMS-X (Estoque, Recebimento, Expedição, Hub de Integração).* <https://dev.senior.com.br>
- HOHPE, G.; WOOLF, B. *Enterprise Integration Patterns: Designing, Building, and Deploying Messaging Solutions.* Addison-Wesley, 2003.
- RABBITMQ. *Dead Letter Exchanges / Time-To-Live and Expiration.* <https://www.rabbitmq.com/docs>
- RICHARDSON, C. *Pattern: Transactional outbox.* microservices.io.
