# Plano de Integração: TOTVS Protheus × Senior WMS

> ## ⚠️ Trabalho acadêmico
> Este repositório tem **finalidade exclusivamente acadêmica**. É o trabalho do **Grupo 1 (Karol, Luiz e Pedro)** na disciplina **Integração com Reuso de Software**, da **UNIJUÍ, Campus Santa Rosa** (*Atividade de Avaliação 4: Seminário sobre estratégias de integração*).
>
> - Não tem uso comercial e **não tem vínculo** com a TOTVS nem com a Senior Sistemas. *TOTVS Protheus* e *Senior WMS* são marcas de seus respectivos donos.
> - A empresa **AgroMetal Noroeste** é **fictícia**. Volumes, prazos e custos são **estimativas didáticas**.
> - O protótipo **simula** os sistemas. Não usa nem acessa nenhum ambiente real.

## Sobre o trabalho

**Cenário:** integrar o ERP de manufatura **TOTVS Protheus** (instalado na fábrica) com o **Senior WMS** (nuvem, Senior X Platform). Não existe conector pronto entre os dois.

**Estratégia:** integração **assíncrona orientada a eventos**, com **message broker local (RabbitMQ)** e um serviço de integração **Hub-and-Spoke** em Java. Padrões usados: Transactional Outbox, Message Translator + Modelo Canônico, Idempotent Receiver, Retry e Dead Letter Channel, entre outros.

## Conteúdo

| Arquivo | O que é |
|---|---|
| 📄 [`docs/01-plano-de-integracao.md`](docs/01-plano-de-integracao.md) | **Plano de Integração completo**: 1. Cenário, 2. Estratégia, 3. Demonstração, 4. Quadro 01 |
| 📄 [`docs/Plano-de-Integracao-Protheus-x-Senior-WMS.docx`](docs/Plano-de-Integracao-Protheus-x-Senior-WMS.docx) / [`.pdf`](docs/Plano-de-Integracao-Protheus-x-Senior-WMS.pdf) | O mesmo plano em Word e PDF, para **entregar** |
| 🎤 [`docs/02-roteiro-apresentacao.md`](docs/02-roteiro-apresentacao.md) | **Falas de cada integrante**, slide a slide, com tempos e perguntas prováveis |
| 📊 [`slides/Apresentacao-Protheus-x-Senior-WMS.pptx`](slides/Apresentacao-Protheus-x-Senior-WMS.pptx) / [`.pdf`](slides/Apresentacao-Protheus-x-Senior-WMS.pdf) | 18 slides. Cada slide tem um selo com quem apresenta e a fala nas **anotações do apresentador** |
| 💻 [`demo/`](demo) | **Protótipo executável em Java** (só precisa do Java 17+) com 4 cenários: fluxo normal, WMS fora do ar, mensagem duplicada e mensagem inválida |
| ⚙️ [`demo/infra/rabbitmq/`](demo/infra/rabbitmq) | Configuração do RabbitMQ proposta para produção (filas, retry com TTL, DLQ) |

## Divisão da apresentação (15 a 20 min)

| Integrante | Parte | Slides | Tempo |
|---|---|---|---|
| **Luiz** | 1 · Cenário: negócio, sistemas, fluxos, requisitos e restrições | 1–6 | ~5 min |
| **Karol** | 2 · Estratégia: por que, por que não, padrões, Quadro 01, relação com o bimestre | 7–12 | ~6 min |
| **Pedro** | 3 · Demonstração: arquitetura, passo a passo, falhas, demo, implantação, conclusão | 13–18 | ~7 min |

## Rodar a demonstração

```bash
cd demo
./executar.sh --pausar      # Linux/macOS/Git Bash
executar.bat --pausar       # Windows
```

## Referências principais

- TOTVS: TDN, *REST ADVPL / REST com ERP Microsiga Protheus*
- Senior Sistemas: Portal de Documentação, *Integração ERP × Gestão de Armazenagem | WMS*; dev.senior.com.br, *APIs Senior X (WMS-X)*
- Hohpe, G.; Woolf, B. *Enterprise Integration Patterns*. Addison-Wesley, 2003.
