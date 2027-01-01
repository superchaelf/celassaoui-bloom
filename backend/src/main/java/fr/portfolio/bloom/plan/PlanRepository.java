package fr.portfolio.bloom.plan;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import fr.portfolio.bloom.plan.PlanItem.Status;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class PlanRepository {

	private final JdbcClient jdbc;

	PlanRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/** Returns false if this course or certification is already suggested or in the plan (unique index). */
	boolean add(PlanItem item) {
		return jdbc.sql("""
				INSERT INTO plan_item (id, catalog_id, due_date, reason, status)
				VALUES (:id, :catalogId, :dueDate, :reason, :status)
				ON CONFLICT (catalog_id) WHERE status IN ('SUGGESTED', 'ACTIVE') DO NOTHING""")
			.param("id", item.id())
			.param("catalogId", item.catalogId())
			.param("dueDate", item.dueDate())
			.param("reason", item.reason())
			.param("status", item.status().name())
			.update() == 1;
	}

	List<PlanItem> list() {
		return jdbc.sql("SELECT * FROM plan_item WHERE status <> 'REMOVED' ORDER BY due_date, created_at")
			.query(PlanItem.class)
			.list();
	}

	Optional<PlanItem> findOpen(String catalogId) {
		return jdbc.sql("SELECT * FROM plan_item WHERE catalog_id = :catalogId AND status IN ('SUGGESTED', 'ACTIVE')")
			.param("catalogId", catalogId)
			.query(PlanItem.class)
			.optional();
	}

	Optional<PlanItem> find(UUID id) {
		return jdbc.sql("SELECT * FROM plan_item WHERE id = :id").param("id", id).query(PlanItem.class).optional();
	}

	/** Changes the status only if it still has the expected value: the database settles double clicks. */
	boolean change(UUID id, List<Status> expected, Status next) {
		return jdbc.sql("UPDATE plan_item SET status = :next WHERE id = :id AND status IN (:expected)")
			.param("next", next.name())
			.param("id", id)
			.param("expected", expected.stream().map(Enum::name).toList())
			.update() == 1;
	}

	boolean reschedule(UUID id, LocalDate dueDate) {
		return jdbc.sql("UPDATE plan_item SET due_date = :dueDate WHERE id = :id AND status IN ('SUGGESTED', 'ACTIVE')")
			.param("dueDate", dueDate)
			.param("id", id)
			.update() == 1;
	}

}
