package com.imperialpalace.payment;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Geração do "copia e cola" do PIX no padrão BR Code (EMV) do Banco Central,
 * com CRC16-CCITT. O QR Code gerado a partir desta string é um QR válido
 * (em modo demonstração, a chave é de exemplo — nenhum valor é cobrado).
 *
 * Campos: 00 formato, 26 conta do recebedor (GUI br.gov.bcb.pix + chave),
 * 52 MCC, 53 moeda (986 = BRL), 54 valor, 58 país, 59 nome, 60 cidade,
 * 62 txid, 63 CRC16.
 */
public final class BrCode {

    private BrCode() {}

    /** Gera o copia-e-cola do PIX para uma chave, valor e txid. */
    public static String gerar(String chavePix, BigDecimal valor, String txid) {
        String txidLimpo = (txid == null ? "" : txid.replaceAll("[^A-Za-z0-9]", ""))
                .substring(0, Math.min(25, txid == null ? 0 : txid.replaceAll("[^A-Za-z0-9]", "").length()));
        if (txidLimpo.isBlank()) txidLimpo = "IMPERIALPALACE";
        String valorStr = valor.setScale(2, RoundingMode.HALF_UP).toPlainString();

        String conta = campo("00", "br.gov.bcb.pix") + campo("01", chavePix);
        String payload = campo("00", "01")
                + campo("26", conta)
                + campo("52", "0000")
                + campo("53", "986")
                + campo("54", valorStr)
                + campo("58", "BR")
                + campo("59", "IMPERIAL PALACE")
                + campo("60", "SAO PAULO")
                + campo("62", campo("05", txidLimpo))
                + "6304";
        return payload + crc16Hex(payload);
    }

    /** Campo EMV: ID (2 dígitos) + tamanho (2 dígitos) + valor. */
    private static String campo(String id, String valor) {
        return id + String.format("%02d", valor.length()) + valor;
    }

    /** CRC16-CCITT (poly 0x1021, init 0xFFFF) em hexadecimal maiúsculo. */
    public static String crc16Hex(String dados) {
        int crc = 0xFFFF;
        for (byte b : dados.getBytes(java.nio.charset.StandardCharsets.UTF_8)) {
            crc ^= (b & 0xFF) << 8;
            for (int i = 0; i < 8; i++) {
                crc = (crc & 0x8000) != 0 ? ((crc << 1) ^ 0x1021) & 0xFFFF : (crc << 1) & 0xFFFF;
            }
        }
        return String.format("%04X", crc);
    }

    /** Confere se um copia-e-cola tem o CRC16 correto (os últimos 4 caracteres). */
    public static boolean crcValido(String copiaCola) {
        if (copiaCola == null || copiaCola.length() < 8 || !copiaCola.contains("6304")) return false;
        int i = copiaCola.lastIndexOf("6304");
        String base = copiaCola.substring(0, i + 4);
        String crc = copiaCola.substring(i + 4);
        return crc.length() == 4 && crc.equalsIgnoreCase(crc16Hex(base));
    }
}
