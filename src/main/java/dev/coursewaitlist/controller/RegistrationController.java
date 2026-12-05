package dev.coursewaitlist.controller;

import dev.coursewaitlist.dto.*;
import dev.coursewaitlist.service.RegistrationService;
import jakarta.validation.Valid;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@ApiResponses({
    @ApiResponse(responseCode = "400", description = "Malformed request or invalid learner ID", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
    @ApiResponse(responseCode = "404", description = "Unknown learner", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
    @ApiResponse(responseCode = "409", description = "Prerequisite, seat state, or lock conflict", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class))),
    @ApiResponse(responseCode = "500", description = "Unexpected server failure", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ProblemDetail.class)))
})
@RequestMapping("/api/offering/registrations")
public class RegistrationController {
    private final RegistrationService service;

    public RegistrationController(RegistrationService service) {
        this.service = service;
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Enroll or join the FIFO waitlist")
    @ApiResponse(responseCode = "201", description = "Registration created", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "200", description = "Existing registration returned", useReturnTypeSchema = true)
    public ResponseEntity<EnrollmentResponse> enroll(@Valid @RequestBody EnrollmentRequest request) {
        var result = service.enroll(request.learnerId());
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result);
    }

    @DeleteMapping("/{learnerId}")
    @Operation(summary = "Drop an enrolled seat and promote the earliest eligible learner")
    @ApiResponse(responseCode = "200", description = "Drop completed", useReturnTypeSchema = true)
    public DropResponse drop(@PathVariable long learnerId) {
        return service.drop(learnerId);
    }
}
