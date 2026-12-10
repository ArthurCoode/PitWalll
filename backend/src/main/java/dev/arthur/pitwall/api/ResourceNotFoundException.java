package dev.arthur.pitwall.api;

class ResourceNotFoundException extends RuntimeException {

	ResourceNotFoundException(String message) {
		super(message);
	}

}
