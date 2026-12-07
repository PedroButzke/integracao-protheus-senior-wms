# RabbitMQ: configuração de produção proposta

Este diretório tem a configuração do broker **proposto no plano**. O protótipo em `demo/src` **não precisa dele**, porque usa um broker em memória com a mesma semântica.

## Topologia

```
protheus.eventos (topic) ──produto.# / nf.# / op.# / producao.# / pedido.#──► q.protheus-para-wms ──► Adaptador Senior
wms.eventos      (topic) ──#────────────────────────────────────────────────► q.wms-para-protheus ──► Adaptador Protheus

Retry com backoff:
  o consumidor falhou (erro temporário) → publica a mensagem em q.retry.5s | 30s | 2min | 10min
  com o header "fila-origem" → o TTL expira → integracao.reentrada (headers) → volta para a fila de origem

Dead Letter Channel:
  erro permanente ou tentativas esgotadas → nack(requeue=false) → integracao.erros (fanout) → q.erros → alerta para a TI
```

- As filas principais são do tipo **quorum** (replicadas e duráveis): *Guaranteed Delivery*.
- As mensagens são publicadas como **persistentes** (`delivery_mode = 2`).
- O serviço de integração publica com **publisher confirms** e consome com **ack manual**.

## Como subir

```bash
docker compose up -d
# painel: http://localhost:15672   usuário: integracao   senha: troque-esta-senha
```

> A senha é de exemplo, para uso acadêmico. Em produção, troque a senha e guarde as credenciais num cofre de segredos.
