package com.imperialpalace.web;

/**
 * Sem sessão válida: o cliente não enviou token ou o token expirou.
 * O tratador de erros do {@link HotelController} transforma em 401.
 */
public class NaoAutenticadoException extends RuntimeException {
    public NaoAutenticadoException() {
        super("Faça login para continuar.");
    }

    public NaoAutenticadoException(String mensagem) {
        super(mensagem);
    }
}
