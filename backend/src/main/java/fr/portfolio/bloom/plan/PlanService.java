package fr.portfolio.bloom.plan;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import fr.portfolio.bloom.catalog.CatalogService;
import fr.portfolio.bloom.plan.PlanItem.Status;

import org.springframework.stereotype.Service;

@Service
public class PlanService {

	private final PlanRepository items;

	private final CatalogService catalog;

	PlanService(PlanRepository items, CatalogService catalog) {
		this.items = items;
		this.catalog = catalog;
	}

	List<PlanItem> list() {
		return items.list().stream().filter(item -> catalog.find(item.catalogId()).isPresent()).toList();
	}

	/** Used by the agent: it can only suggest. Returns false if the item is already suggested or planned. */
	public boolean suggest(String catalogId, LocalDate dueDate, String reason) {
		return items.add(create(catalogId, dueDate, reason, Status.SUGGESTED));
	}

	/** Used by the person: straight into the plan. Accepts the agent's suggestion if there is one. */
	PlanItem add(String catalogId, LocalDate dueDate) {
		PlanItem item = create(catalogId, dueDate, "", Status.ACTIVE);
		if (!items.add(item)) {
			PlanItem open = items.findOpen(catalogId).orElseThrow(ConflictException::new);
			items.change(open.id(), List.of(Status.SUGGESTED), Status.ACTIVE);
			return items.find(open.id()).orElseThrow(NotFoundException::new);
		}
		return items.find(item.id()).orElseThrow(NotFoundException::new);
	}

	PlanItem accept(UUID id) {
		return change(id, List.of(Status.SUGGESTED), Status.ACTIVE);
	}

	PlanItem complete(UUID id) {
		return change(id, List.of(Status.ACTIVE), Status.DONE);
	}

	PlanItem remove(UUID id) {
		return change(id, List.of(Status.SUGGESTED, Status.ACTIVE, Status.DONE), Status.REMOVED);
	}

	PlanItem reschedule(UUID id, LocalDate dueDate) {
		checkDate(dueDate);
		items.find(id).orElseThrow(NotFoundException::new);
		if (!items.reschedule(id, dueDate)) {
			throw new ConflictException();
		}
		return items.find(id).orElseThrow(NotFoundException::new);
	}

	private static void checkDate(LocalDate dueDate) {
		if (dueDate.isBefore(LocalDate.now())) {
			throw new IllegalArgumentException("The due date is already past.");
		}
	}

	private PlanItem create(String catalogId, LocalDate dueDate, String reason, Status status) {
		if (catalog.find(catalogId).isEmpty()) {
			throw new IllegalArgumentException("No course or certification has the id " + catalogId + ".");
		}
		checkDate(dueDate);
		if (reason.length() > 500) {
			throw new IllegalArgumentException("The reason must be 500 characters or fewer.");
		}
		return new PlanItem(UUID.randomUUID(), catalogId, dueDate, reason.strip(), status, null);
	}

	private PlanItem change(UUID id, List<Status> expected, Status next) {
		items.find(id).orElseThrow(NotFoundException::new);
		if (!items.change(id, expected, next)) {
			throw new ConflictException();
		}
		return items.find(id).orElseThrow(NotFoundException::new);
	}

	static class NotFoundException extends RuntimeException {

		NotFoundException() {
			super("This plan item does not exist.");
		}

	}

	static class ConflictException extends RuntimeException {

		ConflictException() {
			super("This plan item was already changed. Reload the plan.");
		}

	}

}
