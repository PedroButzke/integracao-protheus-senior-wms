package br.edu.unijui.integracao;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Utilitário mínimo de JSON, só para o protótipo rodar sem bibliotecas externas.
 * Em produção usaríamos Jackson (Spring Boot já traz).
 */
public final class Json {

    private Json() {
    }

    /** Lê um campo simples (texto ou número) do primeiro nível em que aparecer. */
    public static String campo(String json, String nome) {
        Matcher texto = Pattern.compile("\"" + Pattern.quote(nome) + "\"\\s*:\\s*\"(.*?)\"").matcher(json);
        if (texto.find()) {
            return texto.group(1);
        }
        Matcher numero = Pattern.compile("\"" + Pattern.quote(nome) + "\"\\s*:\\s*(-?[0-9.]+)").matcher(json);
        return numero.find() ? numero.group(1) : null;
    }

    /** Devolve os objetos de um array de objetos simples (sem objetos aninhados), como texto. */
    public static List<String> objetosDoArray(String json, String nomeArray) {
        List<String> objetos = new ArrayList<>();
        Matcher array = Pattern.compile("\"" + Pattern.quote(nomeArray) + "\"\\s*:\\s*\\[(.*?)]", Pattern.DOTALL).matcher(json);
        if (!array.find()) {
            return objetos;
        }
        Matcher objeto = Pattern.compile("\\{[^{}]*}").matcher(array.group(1));
        while (objeto.find()) {
            objetos.add(objeto.group());
        }
        return objetos;
    }

    /** Divide um array JSON de objetos de primeiro nível (ex.: resposta de pendências). */
    public static List<String> dividirArray(String jsonArray) {
        List<String> objetos = new ArrayList<>();
        int profundidade = 0;
        int inicio = -1;
        boolean emTexto = false;
        for (int i = 0; i < jsonArray.length(); i++) {
            char c = jsonArray.charAt(i);
            if (c == '"' && (i == 0 || jsonArray.charAt(i - 1) != '\\')) {
                emTexto = !emTexto;
            }
            if (emTexto) {
                continue;
            }
            if (c == '{') {
                if (profundidade == 0) {
                    inicio = i;
                }
                profundidade++;
            } else if (c == '}') {
                profundidade--;
                if (profundidade == 0 && inicio >= 0) {
                    objetos.add(jsonArray.substring(inicio, i + 1));
                }
            }
        }
        return objetos;
    }

    public static String texto(String valor) {
        return valor == null ? "null" : "\"" + valor.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }
}
