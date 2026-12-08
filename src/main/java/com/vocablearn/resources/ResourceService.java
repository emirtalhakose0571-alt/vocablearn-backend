package com.vocablearn.resources;

import java.util.List;

public interface ResourceService {

	/** Yerleşik içerik + yüklenen kaynaklar; filtreleme (sekmeler) istemci tarafında. */
	List<ResourceDto> list(Long userId, boolean admin);

	ResourceDto upload(Long userId, String fileName, byte[] bytes, String exam, String title);

	void delete(Long userId, boolean admin, long resourceId);
}
