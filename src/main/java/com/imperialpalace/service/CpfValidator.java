package com.imperialpalace.service;

/**
 * Validação de CPF (dígitos verificadores) e de passaporte.
 * O check-in online aceita CPF com dígitos válidos ou passaporte.
 */
public final class CpfValidator {

    private CpfValidator() {}

    /** CPF válido: 11 dígitos, não todos iguais, com os 2 dígitos verificadores corretos. */
    public static boolean cpfValido(String cpf) {
        if (cpf == null) return false;
        // CPF com letras é inválido (não "limpa" a letra e aceita o resto):
        // só dígitos e a pontuação usual (. - espaço) são aceitos.
        if (!cpf.trim().matches("[0-9.\\- ]+")) return false;
        String digitos = cpf.replaceAll("\\D", "");
        if (digitos.length() != 11) return false;
        if (digitos.chars().distinct().count() == 1) return false;
        int d1 = digitoVerificador(digitos, 9, 10);
        int d2 = digitoVerificador(digitos, 10, 11);
        return digitos.charAt(9) - '0' == d1 && digitos.charAt(10) - '0' == d2;
    }

    private static int digitoVerificador(String digitos, int quantidade, int pesoInicial) {
        int soma = 0;
        for (int i = 0; i < quantidade; i++) {
            soma += (digitos.charAt(i) - '0') * (pesoInicial - i);
        }
        int resto = soma % 11;
        return resto < 2 ? 0 : 11 - resto;
    }

    /** Passaporte válido: 6 a 20 caracteres alfanuméricos. */
    public static boolean passaporteValido(String passaporte) {
        if (passaporte == null) return false;
        String limpo = passaporte.trim().replaceAll("\\s+", "");
        return limpo.length() >= 6 && limpo.length() <= 20 && limpo.matches("[A-Za-z0-9]+");
    }

    /** Valida o documento conforme o tipo: CPF ou PASSAPORTE. */
    public static boolean documentoValido(String documento, String tipo) {
        if ("PASSAPORTE".equalsIgnoreCase(tipo)) {
            return passaporteValido(documento);
        }
        return cpfValido(documento); // padrão: CPF
    }
}
