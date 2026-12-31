package com.linguamate.course;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.*;
import com.linguamate.auth.Accounts.Profile;
import com.linguamate.common.*;
import jakarta.validation.Valid;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import java.sql.*;
import java.time.Instant;
import java.util.*;

@RestController
@RequestMapping("/api/v1")
@Transactional(readOnly=true)
public class HistoryApi {
    private final NamedParameterJdbcTemplate db;
    private final ObjectMapper json;
    public HistoryApi(NamedParameterJdbcTemplate db,ObjectMapper json) {
        this.db=db;
        this.json=json;
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Overview(int startedCount,int completedCount,Instant lastStudiedAt,Long resumeCourseId,Long resumeSessionId) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Activity(String type,Long resourceId,String title,String status,Instant occurredAt,Long courseId) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record ChatBrief(Long id,Long scenarioId,String title,String level,Long versionId,Long courseId,
                     String status,Instant startedAt,Instant updatedAt,Instant endedAt) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Message(Long id,int sequence,String speaker,String status,String body,String hint) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Chat(ChatBrief conversation,List<Message> messages,JsonNode review) {}

    enum Type { COURSE, PRACTICE, CONVERSATION }
    enum Status { IN_PROGRESS, COMPLETED }
    enum ChatStatus { ACTIVE, REVIEW_PENDING, REVIEW_FAILED, COMPLETED }

    private static final String CHATS="""
        SELECT c.*,v.course_id,COALESCE(c.scenario_snapshot->>'$.title',s.title) title
        FROM conversations c JOIN conversation_scenarios s ON s.id=c.scenario_id
        LEFT JOIN course_versions v ON v.id=c.version_id WHERE c.user_id=:uid
        """;
    private static final String ACTIVITIES="""
        SELECT 'COURSE' category,p.course_id resource,p.course_id,v.title,p.status,p.last_studied_at happened
        FROM learning_records p JOIN course_versions v ON v.live_course_id=p.course_id WHERE p.user_id=:uid
        UNION ALL
        SELECT 'PRACTICE',s.id,v.course_id,v.title,s.status,s.updated_at
        FROM exercise_sessions s JOIN course_versions v ON v.id=s.version_id WHERE s.user_id=:uid
        UNION ALL
        SELECT 'CONVERSATION',c.id,c.course_id,c.title,c.status,c.updated_at FROM (
        """+CHATS+") c";

    private MapSqlParameterSource params(Profile user) { return new MapSqlParameterSource("uid",user.id()); }
    private static Instant instant(ResultSet row,String col) throws SQLException {
        var ts=row.getTimestamp(col);
        return ts==null?null:ts.toInstant();
    }

    private <T> PageQuery.Result<T> page(PageQuery page,String query,String order,MapSqlParameterSource params,RowMapper<T> mapper) {
        long count=db.queryForObject("SELECT COUNT(*) FROM ("+query+") filtered",params,Long.class);
        params.addValue("size",page.size()).addValue("skip",page.offset());
        return page.result(db.query(query+" ORDER BY "+order+" LIMIT :size OFFSET :skip",params,mapper),count);
    }

    enum Source { PRACTICE, CONVERSATION }
    enum Kind { GRAMMAR, UNNATURAL }
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Mistake(Long id,String kind,String original,String corrected,String explanation,Instant occurredAt,
                   Long courseId,String courseTitle,Long sessionId,Long questionId,Long conversationId,Long messageId) {}

    @GetMapping("/me/errors")
    public PageQuery.Result<Mistake> mistakes(@AuthenticationPrincipal Profile user,@Valid @ModelAttribute PageQuery page,
            @RequestParam(required=false) Source source,@RequestParam(required=false) Kind kind,
            @RequestParam(required=false) Long courseId) {
        var args=params(user);
        String sql="""
            SELECT e.*,v.course_id,v.title,a.session_id,a.exercise_id,m.conversation_id,
                a.question_snapshot->'$.options' options_json
            FROM error_records e
            LEFT JOIN exercise_attempts a ON a.id=e.attempt_id AND a.user_id=e.user_id
            LEFT JOIN conversation_messages m ON m.id=e.message_id AND m.user_id=e.user_id
            LEFT JOIN conversations c ON c.id=m.conversation_id AND c.user_id=e.user_id
            LEFT JOIN course_versions v ON v.id=COALESCE(a.version_id,c.version_id,e.version_id)
            WHERE e.user_id=:uid
            """;
        if(source!=null) sql+=source==Source.PRACTICE?" AND a.id IS NOT NULL":" AND m.id IS NOT NULL";
        if(kind!=null) {sql+=" AND e.kind=:kind";args.addValue("kind",kind.name());}
        if(courseId!=null) {sql+=" AND v.course_id=:course";args.addValue("course",courseId);}
        return page(page,sql,"e.occurred_at DESC,e.id DESC",args,(r,i)->{
            String original=r.getString("original_text");
            String options=r.getString("options_json");
            if(options!=null) {
                try {
                    for(var opt:json.readTree(options)) if(original.equals(opt.path("id").asText())) {
                        original+=" · "+opt.path("text").asText();
                        break;
                    }
                } catch(java.io.IOException ex) {throw new IllegalStateException(ex);}
            }
            return new Mistake(r.getLong("id"),r.getString("kind"),original,r.getString("corrected_text"),
                r.getString("explanation"),instant(r,"occurred_at"),r.getObject("course_id",Long.class),
                r.getString("title"),r.getObject("session_id",Long.class),r.getObject("exercise_id",Long.class),
                r.getObject("conversation_id",Long.class),r.getObject("message_id",Long.class));
        });
    }

    @GetMapping("/me/progress")
    public Overview progress(@AuthenticationPrincipal Profile user) {
        var args=params(user);
        var active=db.queryForList("""
            SELECT id FROM exercise_sessions WHERE user_id=:uid AND status='IN_PROGRESS'
            ORDER BY updated_at DESC,id DESC LIMIT 1
            """,args,Long.class);
        var course=db.queryForList("""
            SELECT p.course_id FROM learning_records p JOIN course_versions v ON v.live_course_id=p.course_id
            WHERE p.user_id=:uid AND p.status='IN_PROGRESS' ORDER BY p.last_studied_at DESC,p.course_id DESC LIMIT 1
            """,args,Long.class);
        return db.queryForObject("""
            SELECT COUNT(*) started,COUNT(CASE WHEN status='COMPLETED' THEN 1 END) finished,
              (SELECT MAX(happened) FROM (
            """+ACTIVITIES+") a) latest FROM learning_records WHERE user_id=:uid",args,
            (r,i)->new Overview(r.getInt("started"),r.getInt("finished"),instant(r,"latest"),
                course.isEmpty()?null:course.getFirst(),active.isEmpty()?null:active.getFirst()));
    }

    @GetMapping("/me/activities")
    public PageQuery.Result<Activity> activities(@AuthenticationPrincipal Profile user,@Valid @ModelAttribute PageQuery page,
            @RequestParam(required=false) Type type,@RequestParam(required=false) Status status) {
        var args=params(user);
        String sql="SELECT * FROM ("+ACTIVITIES+") a WHERE 1=1";
        if(type!=null) {sql+=" AND category=:type";args.addValue("type",type.name());}
        if(status!=null) {sql+=" AND status=:status";args.addValue("status",status.name());}
        return page(page,sql,"happened DESC,resource DESC,category",args,(r,i)->new Activity(
            r.getString("category"),r.getLong("resource"),r.getString("title"),r.getString("status"),
            instant(r,"happened"),r.getObject("course_id",Long.class)));
    }

    @GetMapping("/me/practice-sessions")
    public PageQuery.Result<PracticeApi.Brief> practices(@AuthenticationPrincipal Profile user,@Valid @ModelAttribute PageQuery page,
            @RequestParam(required=false) Status status,@RequestParam(required=false) Long courseId) {
        var args=params(user);
        String sql="""
            SELECT s.*,v.course_id,v.title,(SELECT COUNT(*) FROM exercise_attempts a
                WHERE a.session_id=s.id AND a.status='GRADED') graded
            FROM exercise_sessions s JOIN course_versions v ON v.id=s.version_id WHERE s.user_id=:uid
            """;
        if(status!=null) {sql+=" AND s.status=:status";args.addValue("status",status.name());}
        if(courseId!=null) {sql+=" AND v.course_id=:course";args.addValue("course",courseId);}
        return page(page,sql,"s.updated_at DESC,s.id DESC",args,(r,i)->new PracticeApi.Brief(
            r.getLong("id"),r.getLong("course_id"),r.getLong("version_id"),r.getString("title"),r.getString("status"),
            r.getInt("graded"),r.getInt("question_count"),instant(r,"updated_at"),r.getString("practice_mode")));
    }

    private ChatBrief brief(ResultSet r,int i) throws SQLException {
        return new ChatBrief(r.getLong("id"),r.getLong("scenario_id"),r.getString("title"),r.getString("jlpt_level"),
            r.getObject("version_id",Long.class),r.getObject("course_id",Long.class),r.getString("status"),
            instant(r,"created_at"),instant(r,"updated_at"),instant(r,"ended_at"));
    }

    @GetMapping("/me/conversations")
    public PageQuery.Result<ChatBrief> chats(@AuthenticationPrincipal Profile user,@Valid @ModelAttribute PageQuery page,
            @RequestParam(required=false) ChatStatus status) {
        var args=params(user);
        String sql=CHATS;
        if(status!=null) {sql+=" AND c.status=:status";args.addValue("status",status.name());}
        return page(page,sql,"c.updated_at DESC,c.id DESC",args,this::brief);
    }

    @GetMapping("/conversations/{id}")
    public Chat chat(@AuthenticationPrincipal Profile user,@PathVariable Long id) {
        var args=params(user).addValue("id",id);
        var conversation=db.query(CHATS+" AND c.id=:id",args,this::brief).stream().findFirst()
            .orElseThrow(()->new ApiFailure(ApiFailure.Code.RESOURCE_NOT_FOUND));
        var messages=db.query("""
            SELECT id,seq_no,speaker,status,body,hint_text FROM conversation_messages
            WHERE user_id=:uid AND conversation_id=:id ORDER BY seq_no
            """,args,(r,i)->new Message(r.getLong("id"),r.getInt("seq_no"),r.getString("speaker"),
                r.getString("status"),r.getString("body"),r.getString("hint_text")));
        JsonNode review=null;
        if(conversation.status.equals("COMPLETED")) {
            String raw=db.queryForObject("SELECT review_json FROM conversations WHERE user_id=:uid AND id=:id",args,String.class);
            try {review=json.readTree(raw);} catch(java.io.IOException e) {throw new IllegalStateException(e);}
        }
        return new Chat(conversation,messages,review);
    }
}
