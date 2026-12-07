package ru.example.asciivideo.exception;

/** Signals a failure that the user can understand and act on (bad file, decoder error, write error...). */
public class ConversionException extends Exception {

    private static final long serialVersionUID = 1L;

    public ConversionException(String message) {
        super(message);
    }

    public ConversionException(String message, Throwable cause) {
        super(message, cause);
    }
}
