package fr.portfolio.bloom.plan;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import fr.portfolio.bloom.plan.PlanService.ConflictException;
import fr.portfolio.bloom.plan.PlanService.NotFoundException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/plan")
class PlanController {

	private final PlanService plan;

	PlanController(PlanService plan) {
		this.plan = plan;
	}

	@GetMapping
	List<PlanItem> list() {
		return plan.list();
	}

	// Requiring JSON stops another website from acting without the person knowing (see NewsController).
	@PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
	@ResponseStatus(HttpStatus.CREATED)
	PlanItem add(@Valid @RequestBody Addition addition) {
		return plan.add(addition.catalogId(), addition.dueDate());
	}

	@PostMapping(path = "/{id}/accept", consumes = MediaType.APPLICATION_JSON_VALUE)
	PlanItem accept(@PathVariable UUID id) {
		return plan.accept(id);
	}

	@PostMapping(path = "/{id}/complete", consumes = MediaType.APPLICATION_JSON_VALUE)
	PlanItem complete(@PathVariable UUID id) {
		return plan.complete(id);
	}

	@PostMapping(path = "/{id}/remove", consumes = MediaType.APPLICATION_JSON_VALUE)
	PlanItem remove(@PathVariable UUID id) {
		return plan.remove(id);
	}

	@PostMapping(path = "/{id}/due-date", consumes = MediaType.APPLICATION_JSON_VALUE)
	PlanItem reschedule(@PathVariable UUID id, @Valid @RequestBody NewDate date) {
		return plan.reschedule(id, date.dueDate());
	}

	record NewDate(@NotNull LocalDate dueDate) {
	}

	record Addition(@NotBlank String catalogId, @NotNull LocalDate dueDate) {
	}

	@ExceptionHandler
	ProblemDetail invalid(IllegalArgumentException e) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
	}

	@ExceptionHandler
	ProblemDetail unknown(NotFoundException e) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
	}

	@ExceptionHandler
	ProblemDetail conflict(ConflictException e) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
	}

}
