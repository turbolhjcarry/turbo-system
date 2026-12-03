package com.turbo.system.common.sequence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "sequence_counter")
public class SequenceCounter {

    @Id
    @Column(name = "seq_name", length = 64)
    private String seqName;

    @Column(name = "counter_value", nullable = false)
    private long counterValue;
}
