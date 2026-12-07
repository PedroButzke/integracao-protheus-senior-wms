package br.edu.unijui.integracao;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Broker de mensagens EM MEMÓRIA que reproduz a semântica configurada no RabbitMQ de produção
 * (ver demo/infra/rabbitmq/definitions.json):
 *
 *  - exchange do tipo topic -> filas vinculadas por padrão de routing key (Publish-Subscribe);
 *  - fila ponto a ponto com um consumidor (Point-to-Point Channel);
 *  - ack quando o consumidor processa com sucesso;
 *  - erro temporário -> retry com atraso crescente (filas de retry com TTL no RabbitMQ);
 *  - esgotou as tentativas ou erro permanente -> Dead Letter Channel (fila q.erros).
 *
 * Existe só para a demonstração rodar em qualquer computador com Java, sem instalar nada.
 */
public class BrokerEmMemoria {

    public static final String FILA_ERROS = "q.erros";

    /** Atrasos do retry. Em produção: 5 s, 30 s, 2 min e 10 min. Na demo, encurtados. */
    private final long[] atrasosRetryMs;

    private final Map<String, LinkedBlockingQueue<Entrega>> filas = new ConcurrentHashMap<>();
    private final Map<String, List<Vinculo>> vinculos = new ConcurrentHashMap<>();
    private final ScheduledExecutorService agendador = Executors.newScheduledThreadPool(2);

    public BrokerEmMemoria(long... atrasosRetryMs) {
        this.atrasosRetryMs = atrasosRetryMs;
        declararFila(FILA_ERROS);
    }

    public void declararFila(String nomeFila) {
        filas.computeIfAbsent(nomeFila, n -> new LinkedBlockingQueue<>());
    }

    public void vincular(String exchange, String padraoRoutingKey, String fila) {
        declararFila(fila);
        vinculos.computeIfAbsent(exchange, e -> new CopyOnWriteArrayList<>()).add(new Vinculo(padraoRoutingKey, fila));
    }

    /** Publica no exchange; a mensagem é copiada para cada fila cujo padrão casar com a routing key. */
    public void publicar(String exchange, String routingKey, String mensagem) {
        List<Vinculo> destinos = vinculos.getOrDefault(exchange, List.of());
        for (Vinculo vinculo : destinos) {
            if (vinculo.aceita(routingKey)) {
                filas.get(vinculo.fila()).add(new Entrega(mensagem, routingKey, 0));
                Log.broker("publicada em " + exchange + " [" + routingKey + "] -> fila " + vinculo.fila());
            }
        }
    }

    /** Inicia um consumidor dedicado para a fila (uma thread). */
    public void consumir(String nomeFila, Consumidor consumidor) {
        LinkedBlockingQueue<Entrega> fila = filas.get(nomeFila);
        Thread thread = new Thread(() -> {
            while (!Thread.currentThread().isInterrupted()) {
                try {
                    Entrega entrega = fila.take();
                    processarEntrega(nomeFila, entrega, consumidor);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }, "consumidor-" + nomeFila);
        thread.setDaemon(true);
        thread.start();
    }

    public int tamanho(String nomeFila) {
        return filas.get(nomeFila).size();
    }

    public List<String> mensagensNaFilaDeErros() {
        return filas.get(FILA_ERROS).stream().map(Entrega::mensagem).toList();
    }

    public void encerrar() {
        agendador.shutdownNow();
    }

    private void processarEntrega(String nomeFila, Entrega entrega, Consumidor consumidor) {
        try {
            consumidor.processar(entrega.mensagem());
            // sucesso = ack: a mensagem sai definitivamente da fila
        } catch (ErroTemporario e) {
            reagendarOuDescartar(nomeFila, entrega, e.getMessage());
        } catch (ErroPermanente e) {
            enviarParaFilaDeErros(nomeFila, entrega, "erro permanente: " + e.getMessage());
        }
    }

    private void reagendarOuDescartar(String nomeFila, Entrega entrega, String motivo) {
        int proximaTentativa = entrega.tentativas() + 1;
        if (proximaTentativa > atrasosRetryMs.length) {
            enviarParaFilaDeErros(nomeFila, entrega, "esgotou " + atrasosRetryMs.length + " tentativas (" + motivo + ")");
            return;
        }
        long atraso = atrasosRetryMs[proximaTentativa - 1];
        Log.broker("NACK (" + motivo + ") -> retry " + proximaTentativa + "/" + atrasosRetryMs.length
                + " em " + atraso / 1000 + "s  [fila " + nomeFila + "]");
        agendador.schedule(
                () -> filas.get(nomeFila).add(new Entrega(entrega.mensagem(), entrega.routingKey(), proximaTentativa)),
                atraso, TimeUnit.MILLISECONDS);
    }

    private void enviarParaFilaDeErros(String nomeFila, Entrega entrega, String motivo) {
        filas.get(FILA_ERROS).add(entrega);
        Log.erro("mensagem " + Json.campo(entrega.mensagem(), "idMensagem") + " da fila " + nomeFila
                + " -> DEAD LETTER (" + FILA_ERROS + "): " + motivo + "  >> alerta enviado para a TI");
    }

    @FunctionalInterface
    public interface Consumidor {
        void processar(String mensagem) throws ErroTemporario, ErroPermanente;
    }

    /** Falha que pode se resolver sozinha (sistema fora do ar, timeout): vale tentar de novo. */
    public static class ErroTemporario extends Exception {
        public ErroTemporario(String mensagem) {
            super(mensagem);
        }
    }

    /** Falha que não se resolve tentando de novo (dado inválido): vai direto para a DLQ. */
    public static class ErroPermanente extends Exception {
        public ErroPermanente(String mensagem) {
            super(mensagem);
        }
    }

    private record Entrega(String mensagem, String routingKey, int tentativas) {
    }

    private record Vinculo(String padrao, String fila) {
        boolean aceita(String routingKey) {
            if (padrao.equals("#")) {
                return true;
            }
            if (padrao.endsWith(".#")) {
                return routingKey.startsWith(padrao.substring(0, padrao.length() - 1));
            }
            return padrao.equals(routingKey);
        }
    }
}
