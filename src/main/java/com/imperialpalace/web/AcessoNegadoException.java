package com.imperialpalace.web;

/**
 * Sessão válida, mas a ação não pertence a quem pediu: reserva de outra
 * conta, ou cargo sem permissão para a área. O tratador de erros do
 * {@link HotelController} transforma em 403.
 */
public class AcessoNegadoException extends RuntimeException {
    public AcessoNegadoException() {
        super("Você não tem acesso a esta reserva.");
    }

    public AcessoNegadoException(String mensagem) {
        super(mensagem);
    }
}
