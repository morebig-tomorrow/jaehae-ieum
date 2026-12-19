package com.example.jaehaeieum.evidence;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** @param localDir 로컬 디스크 저장 위치. Object Storage 제품이 정해지면 바꾼다. */
@ConfigurationProperties("jaehae.storage")
public record StorageProperties(String localDir) {
}
