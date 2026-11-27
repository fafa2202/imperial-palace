package com.imperialpalace.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** CPF com dígitos verificadores e passaporte, usados no check-in online. */
class CpfValidatorTest {

    @Test
    void cpfValidoAceito() {
        assertTrue(CpfValidator.cpfValido("52998224725"));
        assertTrue(CpfValidator.cpfValido("529.982.247-25"));
    }

    @Test
    void cpfInvalidoRecusado() {
        assertFalse(CpfValidator.cpfValido("11111111111"), "todos os dígitos iguais");
        assertFalse(CpfValidator.cpfValido("12345678900"), "dígitos verificadores errados");
        assertFalse(CpfValidator.cpfValido("52998224726"), "último dígito errado");
        assertFalse(CpfValidator.cpfValido("123"), "curto demais");
        assertFalse(CpfValidator.cpfValido(null));
    }

    @Test
    void passaporteValidoAceito() {
        assertTrue(CpfValidator.passaporteValido("AB123456"));
        assertTrue(CpfValidator.passaporteValido("CD987654321"));
    }

    @Test
    void passaporteInvalidoRecusado() {
        assertFalse(CpfValidator.passaporteValido("AB12"), "curto demais");
        assertFalse(CpfValidator.passaporteValido("AB-123456"), "traço não vale");
        assertFalse(CpfValidator.passaporteValido(null));
    }

    @Test
    void documentoValidoPorTipo() {
        assertTrue(CpfValidator.documentoValido("52998224725", "CPF"));
        assertFalse(CpfValidator.documentoValido("11111111111", "CPF"));
        assertTrue(CpfValidator.documentoValido("AB123456", "PASSAPORTE"));
        assertFalse(CpfValidator.documentoValido("123", "PASSAPORTE"));
    }
}
