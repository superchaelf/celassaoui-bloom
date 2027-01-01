package fr.portfolio.bloom.plan;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/** A step of the learning plan. Suggested by the agent, it joins the plan only once a person accepts it. */
public record PlanItem(UUID id, String catalogId, LocalDate dueDate, String reason, Status status,
		OffsetDateTime createdAt) {

	public enum Status {

		SUGGESTED, ACTIVE, DONE, REMOVED

	}

}
