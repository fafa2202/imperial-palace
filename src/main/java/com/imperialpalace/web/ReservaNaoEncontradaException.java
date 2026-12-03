package com.imperialpalace.web;

/**
 * Consulta pública por código + e-mail: código errado OU e-mail errado
 * devolvem o MESMO 404 ("reserva não encontrada"), sem revelar qual dos
 * dois falhou — para ninguém testar códigos alheios.
 */
public class ReservaNaoEncontradaException extends RuntimeException {
    public ReservaNaoEncontradaException() {
        super("Reserva não encontrada — confira o código e o e-mail da reserva.");
    }
}
