package com.example.jaehaeieum.evidence;

import java.io.InputStream;

import org.springframework.core.io.Resource;

/** 사진 파일 저장소. MVP는 로컬 디스크 구현만 있다. */
public interface EvidenceStorage {

    /** 파일을 저장하고 storageKey를 돌려준다. */
    String store(InputStream content, String originalFilename);

    Resource load(String storageKey);
}
