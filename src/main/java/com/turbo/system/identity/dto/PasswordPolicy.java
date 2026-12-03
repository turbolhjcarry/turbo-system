package com.turbo.system.identity.dto;

public final class PasswordPolicy {

    public static final String REGEX = "^(?=.*[A-Za-z])(?=.*\\d).{8,64}$";
    public static final String MESSAGE = "密码需为 8~64 位且同时包含字母和数字";

    private PasswordPolicy() {
    }
}
