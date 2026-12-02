package com.candidate_manager.employer.domain;

public final class Nip {

    private static final int[] WEIGHTS = {6, 5, 7, 2, 3, 4, 5, 6, 7};
    private static final int LENGTH = 10;

    private Nip() {
    }

    public static boolean isValid(String nip) {
        if (nip == null || nip.length() != LENGTH || !nip.chars().allMatch(Character::isDigit)) {
            return false;
        }
        int sum = 0;
        for (int index = 0; index < WEIGHTS.length; index++) {
            sum += WEIGHTS[index] * Character.getNumericValue(nip.charAt(index));
        }
        int checkDigit = sum % 11;
        return checkDigit != 10 && checkDigit == Character.getNumericValue(nip.charAt(LENGTH - 1));
    }
}
