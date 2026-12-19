package com.example.jaehaeieum.farmer;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 신고자별 등록 농지(밭·시설). 사용자가 지정한 별칭(name)을 포함해 DB에 보관한다.
 */
@Entity
@Table(name = "farmer_farmland")
class FarmerFarmland {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    Long seq;

    @Column(nullable = false, length = 100)
    String farmerId;

    @Column(nullable = false, length = 100)
    String parcelId;

    @Column(nullable = false, length = 100)
    String name;

    @Column(nullable = false, length = 300)
    String address;

    @Column(nullable = false, length = 80)
    String region;

    @Column(nullable = false, length = 100)
    String cropType;

    Double cultivationAreaM2;

    @Column(nullable = false)
    int sortOrder;

    protected FarmerFarmland() {
    }
}
