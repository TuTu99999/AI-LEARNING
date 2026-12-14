package com.dxh.Elearning.repo;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import com.dxh.Elearning.entity.UserExam;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface UserExamRepository extends JpaRepository<UserExam, Long> {
    @Query("select e from UserExam e join e.user u join e.exam x where " +
            "lower(u.username) like lower(:pattern) escape '\\' or lower(u.email) like lower(:pattern) escape '\\' or " +
            "lower(x.title) like lower(:pattern) escape '\\' or cast(u.id as string) like :pattern escape '\\'")
    Page<UserExam> searchPage(String pattern, Pageable pageable);

    List<UserExam> findAllByUser_Id(Long user_id);
}
