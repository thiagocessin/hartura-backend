package com.hartura.list;

public class ListaNaoConcluivelException extends RuntimeException {

    public ListaNaoConcluivelException(String status) {
        super("Só é possível finalizar listas com status ACTIVE. Status atual: " + status);
    }
}