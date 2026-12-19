package com.example.jaehaeieum.farmer;

import java.time.OffsetDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 신고자(농가) 기본 프로필. 여러 기기·브라우저에서 동일한 농가 정보와 밭 목록을 공유하기 위해 DB에 보관한다.
 */
@Entity
@Table(name = "farmer_profile")
class FarmerProfile {

    @Id
    @Column(length = 100)
    String farmerId;

    @Column(nullable = false, length = 100)
    String name;

    @Column(nullable = false, length = 40)
    String phone;

    @Column(length = 20)
    String birthDate;

    @Column(nullable = false)
    boolean verified;

    @Column(nullable = false, length = 80)
    String bankName;

    @Column(nullable = false, length = 80)
    String accountNumber;

    @Column(nullable = false)
    boolean agreedPrivacy;

    @Column(nullable = false)
    boolean agreedRegistry;

    @Column(nullable = false)
    boolean agreedBank;

    @Column(nullable = false)
    boolean registryLinked;

    @Column(nullable = false)
    OffsetDateTime completedAt;

    @Column(nullable = false)
    OffsetDateTime updatedAt;

    protected FarmerProfile() {
    }
}
