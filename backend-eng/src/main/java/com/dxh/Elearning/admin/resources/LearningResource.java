package com.dxh.Elearning.admin.resources;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.Instant;

@Entity @Table(name="learning_resources", uniqueConstraints=@UniqueConstraint(columnNames={"resourceType","resourceId"}))
@Getter @Setter
public class LearningResource {
    @Id @Column(length=110) private String id;
    @Column(nullable=false,length=20) private String resourceType;
    @Column(nullable=false,length=80) private String resourceId;
    @Lob @Column(nullable=false,columnDefinition="LONGTEXT") private String content;
    @Column(length=1200) private String searchText;
    private boolean published;
    private boolean archived;
    @Column(nullable=false) private Instant updatedAt;
    @Version private Long version;
}
