package com.hospital.ivr.exception;

public class DuplicateBookingException extends RuntimeException {
    public DuplicateBookingException(String message) { super(message); }
}
