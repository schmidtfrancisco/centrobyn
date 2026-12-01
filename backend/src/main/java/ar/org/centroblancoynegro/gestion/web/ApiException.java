package ar.org.centroblancoynegro.gestion.web;

/**
 * Error de negocio que llega al cliente como {@link ApiProblem}. Lo traduce
 * {@link ApiExceptionHandler}.
 */
public class ApiException extends RuntimeException {

    private final transient ApiProblem problem;

    public ApiException(ApiProblem problem) {
        super(problem.code());
        this.problem = problem;
    }

    public ApiProblem getProblem() {
        return problem;
    }
}
