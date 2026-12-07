package com.vocablearn.exercise.session;

import java.util.ArrayList;
import java.util.List;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Everything a session issued, including the answer key. Stored as JSON, never sent to the client as-is. */
@Data
@NoArgsConstructor
public class SessionPayload {

	private List<IssuedItem> items = new ArrayList<>();

	public IssuedItem item(String itemId) {
		return items.stream().filter(i -> i.getItemId().equals(itemId)).findFirst().orElse(null);
	}
}
