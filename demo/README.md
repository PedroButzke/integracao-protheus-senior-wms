# Protótipo: integração Protheus × Senior WMS

Protótipo **executável** do fluxo **F3** do plano: **OP liberada no Protheus → ordem de separação no Senior WMS → separação concluída → transferência no Protheus**.

Roda em qualquer computador com **Java 17 ou superior**, **sem instalar mais nada** (sem Maven, sem Docker, sem banco).

## Como executar

```bash
# Linux / macOS / Git Bash
./executar.sh            # automático (~40 segundos)
./executar.sh --pausar   # espera ENTER entre os cenários (use na apresentação)

# Windows (CMD/PowerShell)
executar.bat
executar.bat --pausar
```

## O que a demo mostra

| Cenário | O que acontece | Padrão demonstrado |
|---|---|---|
| 1. Fluxo normal | OP sai da outbox do Protheus, vira ordem de separação no WMS, o operador separa e o Protheus recebe a transferência | Transactional Outbox, Polling Consumer, Message Translator, Canonical Data Model, Correlation Identifier |
| 2. WMS fora do ar | A API do WMS responde 503; a mensagem fica no broker e tenta de novo (2 s, 4 s...) até o WMS voltar | Guaranteed Delivery, Retry com backoff |
| 3. Reentrega | O mesmo evento chega duas vezes e o segundo é descartado | Idempotent Receiver |
| 4. Mensagem inválida | Produto sem cadastro no WMS (HTTP 422) vai direto para `q.erros`, com alerta | Dead Letter Channel |

## Componentes

| Classe | Papel no plano |
|---|---|
| `ProtheusSimulado` | TOTVS Protheus: outbox **ZW1** + API REST (no real: TLPP no AppServer, `/rest/api/...`) |
| `SeniorWmsSimulado` | Senior WMS na Senior X Platform: API com `Authorization: Bearer` + `client_id` (caminhos **simulados**) |
| `BrokerEmMemoria` | Faz o papel do **RabbitMQ**: exchanges topic, filas, ack/nack, retry e DLQ |
| `ServicoIntegracao` | Serviço de integração (Hub-and-Spoke): adaptadores Protheus e Senior, idempotência |
| `Tradutor` | Message Translator: Protheus ⇄ **modelo canônico** ⇄ Senior |
| `Demonstracao` | Roda os 4 cenários |

> **Aviso:** é um protótipo **acadêmico**. Os endpoints do Senior WMS são simulados (inspirados nos domínios WMS-X da Senior X Platform), e os campos do Protheus seguem o dicionário padrão (`C2_NUM`, `D4_COD`...). Em produção, o broker é o RabbitMQ configurado em [`infra/rabbitmq`](infra/rabbitmq).
