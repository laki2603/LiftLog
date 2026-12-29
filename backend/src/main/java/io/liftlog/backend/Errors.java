package io.liftlog.backend;
import java.util.Map;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
@RestControllerAdvice
class Errors {
    @ExceptionHandler({IllegalArgumentException.class,NullPointerException.class})
    ResponseEntity<Map<String,String>> invalid(RuntimeException e){return ResponseEntity.badRequest().body(Map.of("error","Invalid request"));}
    @ExceptionHandler(IllegalStateException.class)
    ResponseEntity<Map<String,String>> unavailable(IllegalStateException e){return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of("error","Service unavailable"));}
}
