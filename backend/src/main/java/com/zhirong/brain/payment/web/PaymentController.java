package com.zhirong.brain.payment.web;

import com.zhirong.brain.common.ApiResponse;
import com.zhirong.brain.ai.service.AiBusinessInsightService;
import com.zhirong.brain.flow.BusinessFlowService;
import com.zhirong.brain.flow.CrossModuleWorkflowService;
import com.zhirong.brain.system.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/payment")
public class PaymentController {
    private final JdbcTemplate jdbc;
    private final AuthService auth;
    private final BusinessFlowService businessFlow;
    private final CrossModuleWorkflowService crossModuleWorkflow;
    private final AiBusinessInsightService aiInsights;

    public PaymentController(JdbcTemplate jdbc, AuthService auth, BusinessFlowService businessFlow, CrossModuleWorkflowService crossModuleWorkflow, AiBusinessInsightService aiInsights) { this.jdbc = jdbc; this.auth = auth; this.businessFlow = businessFlow; this.crossModuleWorkflow = crossModuleWorkflow;
        this.aiInsights = aiInsights; }

    @GetMapping("/overview")
    public ApiResponse<Map<String, Object>> overview(@RequestHeader(value = "Authorization", required = false) String authorization) {
        AuthService.LoginSession session = readSession(authorization);
        long enterpriseId = session.enterpriseId();
        BigDecimal total = scalar("SELECT COALESCE(SUM(amount),0) FROM payment_order WHERE enterprise_id=?", enterpriseId);
        BigDecimal success = scalar("SELECT COALESCE(SUM(amount),0) FROM payment_order WHERE enterprise_id=? AND status='SUCCESS'", enterpriseId);
        BigDecimal pending = scalar("SELECT COALESCE(SUM(amount),0) FROM payment_order WHERE enterprise_id=? AND status IN ('CREATED','SUBMITTED','PAYING')", enterpriseId);
        int orderCount = count("SELECT COUNT(*) FROM payment_order WHERE enterprise_id=?", enterpriseId);
        int successCount = count("SELECT COUNT(*) FROM payment_order WHERE enterprise_id=? AND status='SUCCESS'", enterpriseId);
        int risks = count("SELECT COUNT(*) FROM payment_risk_event WHERE enterprise_id=? AND status IN ('OPEN','REVIEWING')", enterpriseId);
        int differences = count("SELECT COUNT(*) FROM reconciliation_detail d JOIN reconciliation_batch b ON b.id=d.batch_id WHERE b.enterprise_id=? AND d.status='OPEN'", enterpriseId);
        Map<String,Object> data = new LinkedHashMap<>();
        data.put("totalAmount", total); data.put("successAmount", success); data.put("pendingAmount", pending); data.put("orderCount", orderCount); data.put("successCount", successCount);
        data.put("successRate", orderCount == 0 ? BigDecimal.ZERO : BigDecimal.valueOf(successCount).divide(BigDecimal.valueOf(orderCount), 4, RoundingMode.HALF_UP));
        data.put("riskCount", risks); data.put("differenceCount", differences); data.put("channelCost", scalar("SELECT COALESCE(SUM(t.amount*c.fee_rate+c.fixed_fee),0) FROM payment_transaction t JOIN payment_channel c ON c.id=t.channel_id WHERE t.enterprise_id=? AND t.status='SUCCESS'", enterpriseId));
        return ApiResponse.ok(data);
    }

    @GetMapping("/channels")
    public ApiResponse<List<Map<String,Object>>> channels(@RequestHeader(value = "Authorization", required = false) String authorization) {
        AuthService.LoginSession session = readSession(authorization);
        return ApiResponse.ok(jdbc.queryForList("""
                SELECT id,channel_code AS channelCode,channel_name AS channelName,fee_rate AS feeRate,fixed_fee AS fixedFee,single_limit AS singleLimit,
                       daily_limit AS dailyLimit,supported_currencies AS supportedCurrencies,success_rate AS successRate,avg_response_ms AS avgResponseMs,risk_level AS riskLevel,priority_no AS priorityNo,status
                FROM payment_channel WHERE status='ACTIVE' AND (enterprise_id IS NULL OR enterprise_id=?) ORDER BY priority_no
                """, session.enterpriseId()));
    }

    @GetMapping("/funding-sources")
    public ApiResponse<List<Map<String,Object>>> fundingSources(@RequestHeader(value = "Authorization", required = false) String authorization) {
        AuthService.LoginSession session = readSession(authorization);
        return ApiResponse.ok(crossModuleWorkflow.availableFundingSources(session.enterpriseId()));
    }

    @GetMapping("/methods")
    public ApiResponse<List<Map<String,Object>>> methods(@RequestHeader(value = "Authorization", required = false) String authorization) {
        AuthService.LoginSession session = readSession(authorization);
        return ApiResponse.ok(jdbc.queryForList("""
                SELECT m.id,m.method_code AS methodCode,m.method_name AS methodName,m.method_type AS methodType,m.display_text AS displayText,
                       c.id AS channelId,c.channel_name AS channelName,c.supported_currencies AS supportedCurrencies,c.fee_rate AS feeRate,c.single_limit AS singleLimit,c.success_rate AS successRate
                FROM payment_method m JOIN payment_channel c ON c.id=m.channel_id
                WHERE m.enterprise_id=? AND m.status='ACTIVE' AND c.status='ACTIVE' ORDER BY c.priority_no,m.id
                """, session.enterpriseId()));
    }

    @GetMapping("/channels/recommend")
    public ApiResponse<Map<String,Object>> recommend(@RequestParam BigDecimal amount, @RequestParam(defaultValue = "CNY") String currency, @RequestHeader(value = "Authorization", required = false) String authorization) {
        AuthService.LoginSession session = readSession(authorization);
        List<Map<String,Object>> channels = jdbc.queryForList("""
                SELECT id,channel_code AS channelCode,channel_name AS channelName,fee_rate AS feeRate,fixed_fee AS fixedFee,single_limit AS singleLimit,
                       success_rate AS successRate,avg_response_ms AS avgResponseMs,risk_level AS riskLevel
                FROM payment_channel WHERE status='ACTIVE' AND (enterprise_id IS NULL OR enterprise_id=?) AND (single_limit IS NULL OR single_limit>=?)
                  AND JSON_CONTAINS(supported_currencies, JSON_QUOTE(?))
                ORDER BY priority_no,fee_rate,avg_response_ms LIMIT 1
                """, session.enterpriseId(), amount, currency);
        if (channels.isEmpty()) throw new IllegalArgumentException("没有可承载该金额的可用支付渠道");
        Map<String,Object> item = new LinkedHashMap<>(channels.get(0));
        BigDecimal fee = amount.multiply(number(item.get("feeRate"))).add(number(item.get("fixedFee")));
        item.put("estimatedFee", fee); item.put("currency", currency); item.put("reason", "已过滤币种、单笔限额与停用渠道，再按优先级、费率、成功率和响应时间综合推荐");
        return ApiResponse.ok(item);
    }

    @GetMapping("/orders")
    public ApiResponse<List<Map<String,Object>>> orders(@RequestHeader(value = "Authorization", required = false) String authorization) {
        AuthService.LoginSession session = readSession(authorization);
        String sql = """
            SELECT o.id,o.order_no AS orderNo,o.amount,o.currency,o.settlement_currency AS settlementCurrency,o.fx_rate AS fxRate,o.settlement_amount AS settlementAmount,
                   o.purpose,o.status,o.created_at AS createdAt,p.partner_name AS payeeName,r.business_no AS payableNo,c.channel_name AS channelName,c.channel_code AS channelCode,
                   m.method_name AS methodName,u.real_name AS operatorName,o.created_by AS createdBy,fa.application_no AS fundingApplicationNo,
                   (SELECT ct.transaction_no FROM cash_transaction ct JOIN payment_transaction pt ON pt.id=ct.source_id AND ct.source_type='PAYMENT' WHERE pt.order_id=o.id AND ct.enterprise_id=o.enterprise_id ORDER BY ct.id DESC LIMIT 1) AS cashTransactionNo
            FROM payment_order o JOIN business_partner p ON p.id=o.payee_partner_id LEFT JOIN receivable_payable r ON r.id=o.payable_id LEFT JOIN payment_channel c ON c.id=o.selected_channel_id LEFT JOIN payment_method m ON m.id=o.payment_method_id LEFT JOIN financing_application fa ON fa.id=o.funding_application_id
            JOIN sys_user u ON u.id=o.created_by WHERE o.enterprise_id=?""" + (isAdmin(session) ? "" : " AND o.created_by=?") + " ORDER BY o.created_at DESC,o.id DESC LIMIT 100";
        return ApiResponse.ok(isAdmin(session) ? jdbc.queryForList(sql, session.enterpriseId()) : jdbc.queryForList(sql, session.enterpriseId(), session.userId()));
    }

    @PostMapping("/orders")
    @Transactional
    public ApiResponse<Map<String,Object>> createOrder(@RequestHeader(value = "Authorization", required = false) String authorization, @Valid @RequestBody OrderRequest request, HttpServletRequest servletRequest) {
        AuthService.LoginSession session = businessSession(authorization);
        int partner = count("SELECT COUNT(*) FROM business_partner WHERE id=? AND enterprise_id=? AND status='ACTIVE'", request.payeePartnerId(), session.enterpriseId());
        if (partner == 0) throw new IllegalArgumentException("收款方不存在或已停用");
        String currency = request.currency() == null || request.currency().isBlank() ? "CNY" : request.currency().toUpperCase();
        if (request.payableId() != null) {
            List<Map<String,Object>> payables = jdbc.queryForList("SELECT partner_id AS partnerId,total_amount-settled_amount AS outstanding,currency FROM receivable_payable WHERE id=? AND enterprise_id=? AND business_type='PAYABLE' AND status IN ('OPEN','PARTIAL','OVERDUE')",request.payableId(),session.enterpriseId());
            if (payables.isEmpty()) throw new IllegalArgumentException("关联应付款不存在或已结清");
            Map<String,Object> payable=payables.get(0);
            if (number(payable.get("partnerId")).longValue()!=request.payeePartnerId()) throw new IllegalArgumentException("支付收款方必须与关联应付款的供应商一致");
            if (!currency.equals(String.valueOf(payable.get("currency")))) throw new IllegalArgumentException("支付币种必须与关联应付款的核算币种一致");
            if (request.amount().compareTo(number(payable.get("outstanding")))>0) throw new IllegalArgumentException("支付金额不能超过关联应付款的未结金额");
        }
        List<Map<String,Object>> selectedChannels = request.paymentMethodId() == null ? List.of() : compatibleMethods(session.enterpriseId(), request.amount(), currency, request.paymentMethodId());
        boolean autoRouted = request.paymentMethodId() != null && selectedChannels.isEmpty();
        if (selectedChannels.isEmpty()) selectedChannels = compatibleMethods(session.enterpriseId(), request.amount(), currency, null);
        if (selectedChannels.isEmpty()) throw new IllegalArgumentException("暂无支持 " + currency + " 且可承载该金额的支付方式");
        Map<String,Object> channel = selectedChannels.get(0);
        long paymentMethodId = number(channel.get("methodId")).longValue();
        if (channel.get("singleLimit") != null && request.amount().compareTo(number(channel.get("singleLimit"))) > 0) throw new IllegalArgumentException("支付金额超过所选支付方式单笔限额");
        BigDecimal fxRate = fxRate(currency, "CNY"); BigDecimal settlement = request.amount().multiply(fxRate).setScale(2, RoundingMode.HALF_UP);
        if (request.fundingApplicationId() != null) {
            if (!"CNY".equals(currency)) throw new IllegalArgumentException("跨币种订单暂不能直接占用人民币融资资金，请先完成结汇后再支付");
            crossModuleWorkflow.assertAvailable(session.enterpriseId(), request.fundingApplicationId(), settlement);
        }
        String orderNo = "PAY-" + LocalDate.now().toString().replace("-", "") + "-" + (System.currentTimeMillis() % 100000);
        String key = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO payment_order (enterprise_id,order_no,payable_id,payee_partner_id,payee_account_masked,amount,currency,settlement_currency,fx_rate,settlement_amount,purpose,selected_channel_id,payment_method_id,funding_application_id,route_reason,status,idempotency_key,created_by) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?, 'CREATED',?,?)",
                session.enterpriseId(), orderNo, request.payableId(), request.payeePartnerId(), null, request.amount(), currency, "CNY", fxRate, settlement, request.purpose(), channel.get("id"), paymentMethodId, request.fundingApplicationId(), autoRouted ? "所选支付方式不支持该币种，已自动切换至兼容的支付通道" : "币种与限额过滤后，按优先级、费率、成功率和响应时间推荐", key, session.userId());
        long id = lastId();
        detectOrderRisks(session.enterpriseId(), id, request.amount(), request.payeePartnerId(), number(channel.get("id")).longValue(), request.purpose());
        auth.writeAudit(session.enterpriseId(),session.userId(),"PAYMENT","CREATE_ORDER","payment_order",String.valueOf(id),"SUCCESS",servletRequest.getRemoteAddr(),"{\"orderNo\":\""+orderNo+"\"}");
        return ApiResponse.ok(Map.of("id",id,"orderNo",orderNo,"recommendedChannel",channel,"paymentMethodId",paymentMethodId,"autoRouted",autoRouted,"fxRate",fxRate,"settlementAmount",settlement));
    }

    @PostMapping("/orders/{id}/submit")
    public ApiResponse<Void> submit(@PathVariable long id,@RequestHeader(value="Authorization",required=false) String authorization,HttpServletRequest request) {
        AuthService.LoginSession session = businessSession(authorization);
        int changed=jdbc.update("UPDATE payment_order SET status='SUBMITTED' WHERE id=? AND enterprise_id=? AND status='CREATED'" + ownershipClause(session), ownershipArgs(id, session));
        if(changed==0) throw new IllegalArgumentException("仅已创建订单可提交");
        auth.writeAudit(session.enterpriseId(),session.userId(),"PAYMENT","SUBMIT_ORDER","payment_order",String.valueOf(id),"SUCCESS",request.getRemoteAddr(),"{}");
        return ApiResponse.ok(null);
    }

    @PostMapping("/orders/{id}/checkout")
    @Transactional
    public ApiResponse<Map<String,Object>> checkout(@PathVariable long id,@RequestHeader(value="Authorization",required=false) String authorization,HttpServletRequest request) {
        AuthService.LoginSession session=businessSession(authorization);
        Map<String,Object> order=jdbc.queryForMap("""
                SELECT o.id,o.order_no AS orderNo,o.amount,o.currency,o.settlement_amount AS settlementAmount,
                o.settlement_currency AS settlementCurrency,o.selected_channel_id AS channelId,o.payment_method_id AS methodId,o.status,o.created_by AS createdBy,m.method_code AS methodCode,m.method_name AS methodName
                FROM payment_order o JOIN payment_method m ON m.id=o.payment_method_id WHERE o.id=? AND o.enterprise_id=? FOR UPDATE""",id,session.enterpriseId());
        if (!isAdmin(session) && number(order.get("createdBy")).longValue() != session.userId()) throw new IllegalArgumentException("只能支付本人创建的订单");
        assertPaymentRiskCleared(session.enterpriseId(),id);
        if ("PAYING".equals(order.get("status"))) {
            List<Map<String,Object>> existing=jdbc.queryForList("SELECT id,checkout_no AS checkoutNo,checkout_type AS checkoutType,qr_payload AS qrPayload,GREATEST(1,CEIL(TIMESTAMPDIFF(SECOND,CURRENT_TIMESTAMP(3),expires_at)/60)) AS expiresMinutes FROM payment_checkout WHERE enterprise_id=? AND order_id=? AND state='PENDING' AND expires_at>CURRENT_TIMESTAMP(3) ORDER BY id DESC LIMIT 1",session.enterpriseId(),id);
            if(!existing.isEmpty()) {Map<String,Object> result=new LinkedHashMap<>(existing.get(0));result.put("orderNo",order.get("orderNo"));result.put("amount",order.get("amount"));result.put("currency",order.get("currency"));result.put("methodName",order.get("methodName"));result.put("settlementAmount",order.get("settlementAmount"));result.put("settlementCurrency",order.get("settlementCurrency"));return ApiResponse.ok(result);}
            Integer attempts=jdbc.queryForObject("SELECT COUNT(*) FROM payment_transaction WHERE enterprise_id=? AND order_id=? AND status IN ('SUCCESS','PENDING_REVIEW')",Integer.class,session.enterpriseId(),id);
            if(attempts!=null && attempts>0)throw new IllegalArgumentException("该订单已有付款回调，请刷新并由管理员核验，不可重复付款");
            jdbc.update("UPDATE payment_checkout SET state='EXPIRED' WHERE enterprise_id=? AND order_id=? AND state='PENDING' AND expires_at<=CURRENT_TIMESTAMP(3)",session.enterpriseId(),id);
        } else if(!"SUBMITTED".equals(order.get("status"))) throw new IllegalArgumentException("订单需先提交后才能进入支付收银台");
        String checkoutNo="CK-"+LocalDate.now().toString().replace("-","")+"-"+(System.currentTimeMillis()%100000);
        String type=String.valueOf(order.get("methodCode")).contains("BANK") ? "BANK" : "QR";
        String payload="zhirong://checkout/"+checkoutNo;
        jdbc.update("INSERT INTO payment_checkout(enterprise_id,order_id,payment_method_id,checkout_no,checkout_type,state,qr_payload,expires_at) VALUES(?,?,?,?,?,'PENDING',?,DATE_ADD(CURRENT_TIMESTAMP(3),INTERVAL 15 MINUTE))",session.enterpriseId(),id,order.get("methodId"),checkoutNo,type,payload);
        long checkoutId=lastId(); jdbc.update("UPDATE payment_order SET status='PAYING' WHERE id=?",id);
        Map<String,Object> result = new LinkedHashMap<>();
        result.put("id",checkoutId); result.put("checkoutNo",checkoutNo); result.put("checkoutType",type); result.put("qrPayload",payload);
        result.put("orderNo",order.get("orderNo")); result.put("methodName",order.get("methodName")); result.put("amount",order.get("amount"));
        result.put("currency",order.get("currency")); result.put("settlementAmount",order.get("settlementAmount")); result.put("settlementCurrency",order.get("settlementCurrency")); result.put("expiresMinutes",15);
        return ApiResponse.ok(result);
    }

    @PostMapping("/checkouts/{id}/confirm") @Transactional
    public ApiResponse<Map<String,Object>> confirmCheckout(@PathVariable long id,@RequestHeader(value="Authorization",required=false) String authorization,HttpServletRequest request) {
        AuthService.LoginSession session=businessSession(authorization);
        Map<String,Object> checkout=jdbc.queryForMap("""
                SELECT x.id,x.order_id AS orderId,x.state,o.order_no AS orderNo,o.amount,o.currency,o.selected_channel_id AS channelId,o.created_by AS createdBy
                FROM payment_checkout x JOIN payment_order o ON o.id=x.order_id WHERE x.id=? AND x.enterprise_id=? AND x.expires_at>CURRENT_TIMESTAMP(3) FOR UPDATE""",id,session.enterpriseId());
        if(!isAdmin(session) && number(checkout.get("createdBy")).longValue()!=session.userId()) throw new IllegalArgumentException("只能确认本人创建订单的支付");
        assertPaymentRiskCleared(session.enterpriseId(),number(checkout.get("orderId")).longValue());
        if(!"PENDING".equals(checkout.get("state"))) throw new IllegalArgumentException("该收银台会话已处理或已失效");
        String txnNo="TXN-"+LocalDate.now().toString().replace("-","")+"-"+(System.currentTimeMillis()%100000); String channelNo="SIM-"+checkout.get("channelId")+"-"+txnNo.substring(4);
        jdbc.update("INSERT INTO payment_transaction (enterprise_id,transaction_no,order_id,channel_id,channel_transaction_no,amount,currency,payer_account_masked,status,response_code,response_message,callback_at,callback_verified) VALUES (?,?,?,?,?,?,?,NULL,'PENDING_REVIEW','PENDING_REVIEW','用户已确认付款，等待管理员核验',CURRENT_TIMESTAMP(3),1)",session.enterpriseId(),txnNo,checkout.get("orderId"),checkout.get("channelId"),channelNo,checkout.get("amount"),checkout.get("currency"));
        long transactionId=lastId();
        jdbc.update("INSERT INTO channel_statement (enterprise_id,channel_id,statement_date,channel_transaction_no,order_no,amount,currency,channel_account_masked,transaction_time,raw_json,import_batch_no) VALUES (?,?,CURDATE(),?,?,?,?,?,CURRENT_TIMESTAMP(3),JSON_OBJECT('source','simulated-channel-callback','transactionNo',?),?)",session.enterpriseId(),checkout.get("channelId"),channelNo,checkout.get("orderNo"),checkout.get("amount"),checkout.get("currency"),"模拟渠道清算账",channelNo,"STMT-"+LocalDate.now().toString().replace("-","")+"-SIM");
        jdbc.update("UPDATE payment_checkout SET state='CONFIRMED',payer_reference_masked=?,confirmed_at=CURRENT_TIMESTAMP(3),callback_payload=JSON_OBJECT('result','SUCCESS','verified',true) WHERE id=?", "用户确认付款", id);
        jdbc.update("UPDATE payment_order SET status='PAYMENT_REVIEW' WHERE id=?",checkout.get("orderId"));
        auth.writeAudit(session.enterpriseId(),session.userId(),"PAYMENT","CONFIRM_CHECKOUT","payment_order",String.valueOf(checkout.get("orderId")),"SUCCESS",request.getRemoteAddr(),"{\"transactionNo\":\""+txnNo+"\"}");
        return ApiResponse.ok(Map.of("transactionNo",txnNo,"channelTransactionNo",channelNo,"status","PAYMENT_REVIEW","message","用户付款确认已提交，等待管理员核验后入账"));
    }

    @PostMapping("/orders/{id}/review")
    @Transactional
    public ApiResponse<Void> reviewPayment(@PathVariable long id,@RequestParam String action,@RequestHeader(value="Authorization",required=false) String authorization,HttpServletRequest request){
        AuthService.LoginSession session=adminSession(authorization);
        List<Map<String,Object>> orders=jdbc.queryForList("SELECT id,order_no AS orderNo,payable_id AS payableId,amount,COALESCE(settlement_amount,amount) AS settlementAmount,COALESCE(settlement_currency,currency) AS settlementCurrency,payee_partner_id AS partnerId,selected_channel_id AS channelId,funding_application_id AS fundingApplicationId,purpose FROM payment_order WHERE id=? AND enterprise_id=? AND status='PAYMENT_REVIEW' FOR UPDATE",id,session.enterpriseId());
        if(orders.isEmpty()) throw new IllegalArgumentException("订单不存在或尚未进入待管理员确认状态");
        Map<String,Object> order=orders.get(0);
        List<Map<String,Object>> transactions=jdbc.queryForList("SELECT id FROM payment_transaction WHERE order_id=? AND enterprise_id=? AND status='PENDING_REVIEW' ORDER BY id DESC LIMIT 1",id,session.enterpriseId());
        if(transactions.isEmpty()) throw new IllegalArgumentException("未找到待核验的付款交易");
        Map<String,Object> txn=transactions.get(0);
        if("approve".equals(action)){
            assertPaymentRiskCleared(session.enterpriseId(),id);
            if(order.get("payableId")!=null) {
                BigDecimal remaining=jdbc.queryForObject("SELECT total_amount-settled_amount FROM receivable_payable WHERE id=? AND enterprise_id=? FOR UPDATE",BigDecimal.class,order.get("payableId"),session.enterpriseId());
                if(remaining==null || number(order.get("amount")).compareTo(remaining)>0) throw new IllegalArgumentException("应付款未结余额已变化，当前付款超过剩余金额，请先核实付款及台账，不可重复结算");
            }
            jdbc.update("UPDATE payment_transaction SET status='SUCCESS',response_code='SUCCESS',response_message='管理员已核验入账' WHERE id=?",txn.get("id"));
            jdbc.update("UPDATE payment_order SET status='SUCCESS' WHERE id=?",id);
            businessFlow.recordCashFlow(session.enterpriseId(),session.userId(),"PAYMENT",number(txn.get("id")).longValue(),String.valueOf(order.get("orderNo")),"OUT",number(order.get("settlementAmount")),String.valueOf(order.get("settlementCurrency")),"PAYMENT_OUT",number(order.get("partnerId")).longValue(),"支付订单 "+order.get("orderNo")+" 管理员确认入账");
            if(order.get("fundingApplicationId")!=null) crossModuleWorkflow.allocateConfirmedPayment(session.enterpriseId(),session.userId(),number(order.get("fundingApplicationId")).longValue(),id,number(txn.get("id")).longValue(),number(order.get("settlementAmount")));
            if(order.get("payableId")!=null) jdbc.update("UPDATE receivable_payable SET status=CASE WHEN settled_amount+? >= total_amount THEN 'SETTLED' ELSE 'PARTIAL' END,settled_amount=LEAST(total_amount,settled_amount+?) WHERE id=? AND enterprise_id=?",number(order.get("amount")),number(order.get("amount")),number(order.get("payableId")).longValue(),session.enterpriseId());
            detectOrderRisks(session.enterpriseId(),id,number(order.get("amount")),number(order.get("partnerId")).longValue(),number(order.get("channelId")).longValue(),String.valueOf(order.get("purpose")));
            createLargeRiskIfNeeded(session.enterpriseId(),id,number(txn.get("id")).longValue(),number(order.get("amount")));
            autoReconcileApprovedTransaction(session.enterpriseId(),session.userId(),number(txn.get("id")).longValue(),number(order.get("channelId")).longValue());
        } else if("reject".equals(action)) {
            jdbc.update("UPDATE payment_transaction SET status='FAILED',response_code='REJECTED',response_message='管理员未确认本次付款' WHERE id=?",txn.get("id"));
            jdbc.update("UPDATE payment_order SET status='FAILED' WHERE id=?",id);
        } else throw new IllegalArgumentException("仅支持确认入账或驳回付款");
        auth.writeAudit(session.enterpriseId(),session.userId(),"PAYMENT","REVIEW_PAYMENT","payment_order",String.valueOf(id),"SUCCESS",request.getRemoteAddr(),"{\"action\":\""+action+"\"}");
        return ApiResponse.ok(null);
    }

    @PostMapping("/orders/{id}/close")
    public ApiResponse<Void> close(@PathVariable long id,@RequestParam String reason,@RequestHeader(value="Authorization",required=false) String authorization) {
        AuthService.LoginSession session=adminSession(authorization);
        if(reason==null||reason.isBlank()) throw new IllegalArgumentException("关闭草稿必须填写关闭原因");
        int changed=jdbc.update("UPDATE payment_order SET status='CLOSED' WHERE id=? AND enterprise_id=? AND status='CREATED'",id,session.enterpriseId());
        if(changed==0) throw new IllegalArgumentException("仅未提交的订单草稿可关闭；已提交、支付中或待核验订单必须走付款审核流程");
        return ApiResponse.ok(null);
    }

    @GetMapping("/ai-insights")
    public ApiResponse<Map<String,Object>> aiInsights(@RequestHeader(value="Authorization",required=false) String authorization){
        AuthService.LoginSession session=readSession(authorization);
        return ApiResponse.ok(aiInsights.payment(session.enterpriseId()));
    }

    @GetMapping("/transactions")
    public ApiResponse<List<Map<String,Object>>> transactions(@RequestHeader(value="Authorization",required=false) String authorization){
        AuthService.LoginSession session=readSession(authorization);
        return ApiResponse.ok(jdbc.queryForList("""
                SELECT t.id,t.transaction_no AS transactionNo,t.channel_transaction_no AS channelTransactionNo,t.amount,t.status,t.response_code AS responseCode,
                       t.response_message AS responseMessage,t.request_at AS requestAt,t.callback_at AS callbackAt,t.callback_verified AS callbackVerified,
                       o.order_no AS orderNo,c.channel_name AS channelName
                FROM payment_transaction t JOIN payment_order o ON o.id=t.order_id JOIN payment_channel c ON c.id=t.channel_id
                WHERE t.enterprise_id=? ORDER BY t.request_at DESC,t.id DESC
                """,session.enterpriseId()));
    }

    @PostMapping("/reconciliation/run")
    @Transactional
    public ApiResponse<Map<String,Object>> reconcile(@RequestHeader(value="Authorization",required=false) String authorization){
        AuthService.LoginSession session=adminSession(authorization); long enterpriseId=session.enterpriseId();
        List<Map<String,Object>> recentChannels=jdbc.queryForList("SELECT c.id,c.channel_name AS channelName FROM payment_channel c JOIN payment_transaction t ON t.channel_id=c.id WHERE t.enterprise_id=? AND t.status='SUCCESS' GROUP BY c.id,c.channel_name ORDER BY MAX(t.id) DESC LIMIT 1",enterpriseId);
        Map<String,Object> channel=recentChannels.isEmpty()?jdbc.queryForMap("SELECT id,channel_name AS channelName FROM payment_channel WHERE status='ACTIVE' AND (enterprise_id IS NULL OR enterprise_id=?) ORDER BY priority_no LIMIT 1",enterpriseId):recentChannels.get(0);
        long channelId=number(channel.get("id")).longValue();
        LocalDate date=jdbc.queryForObject("SELECT COALESCE(MAX(statement_date),CURDATE()) FROM channel_statement WHERE enterprise_id=? AND channel_id=?",LocalDate.class,enterpriseId,channelId);
        String batchNo="REC-"+date.toString().replace("-","")+"-"+(System.currentTimeMillis()%100000);
        jdbc.update("INSERT INTO reconciliation_batch (enterprise_id,batch_no,channel_id,statement_date,status,executed_by,started_at) VALUES (?,?,?,?, 'RUNNING',?,CURRENT_TIMESTAMP(3))",enterpriseId,batchNo,channelId,date,session.userId()); long batchId=lastId();
        List<Map<String,Object>> txns=jdbc.queryForList("SELECT id,channel_transaction_no AS channelNo,amount,payer_account_masked AS platformAccount,COALESCE(callback_at,request_at) AS occurredAt FROM payment_transaction WHERE enterprise_id=? AND channel_id=? AND status='SUCCESS'",enterpriseId,channelId);
        int matched=0,diff=0;
        for(Map<String,Object> txn:txns){ List<Map<String,Object>> stmt=jdbc.queryForList("SELECT id,amount,channel_account_masked AS channelAccount,transaction_time AS occurredAt,ABS(TIMESTAMPDIFF(MINUTE,?,transaction_time)) AS minuteGap FROM channel_statement WHERE enterprise_id=? AND channel_id=? AND channel_transaction_no=? ORDER BY minuteGap,id LIMIT 1",txn.get("occurredAt"),enterpriseId,channelId,txn.get("channelNo")); if(stmt.isEmpty()){jdbc.update("INSERT INTO reconciliation_detail(batch_id,transaction_id,difference_type,platform_amount,status) VALUES (?,?,'PLATFORM_ONLY',?,'OPEN')",batchId,txn.get("id"),txn.get("amount"));diff++;}else{Map<String,Object>s=stmt.get(0); long minutes=number(s.get("minuteGap")).longValue();String type=number(txn.get("amount")).compareTo(number(s.get("amount")))!=0?"AMOUNT_MISMATCH":minutes>5?"TIME_MISMATCH":"MATCHED";jdbc.update("INSERT INTO reconciliation_detail(batch_id,transaction_id,statement_id,difference_type,platform_amount,channel_amount,status) VALUES (?,?,?,?,?,?,?)",batchId,txn.get("id"),s.get("id"),type,txn.get("amount"),s.get("amount"),"MATCHED".equals(type)?"RESOLVED":"OPEN");if("MATCHED".equals(type))matched++;else diff++;}}
        List<Map<String,Object>> extra=jdbc.queryForList("SELECT s.id,s.amount FROM channel_statement s LEFT JOIN payment_transaction t ON t.enterprise_id=s.enterprise_id AND t.channel_id=s.channel_id AND t.channel_transaction_no=s.channel_transaction_no WHERE s.enterprise_id=? AND s.channel_id=? AND t.id IS NULL",enterpriseId,channelId);
        for(Map<String,Object>s:extra){jdbc.update("INSERT INTO reconciliation_detail(batch_id,statement_id,difference_type,channel_amount,status) VALUES (?,?,'CHANNEL_ONLY',?,'OPEN')",batchId,s.get("id"),s.get("amount"));diff++;}
        jdbc.update("UPDATE reconciliation_batch SET platform_count=?,channel_count=?,matched_count=?,difference_count=?,status='COMPLETED',finished_at=CURRENT_TIMESTAMP(3) WHERE id=?",txns.size(),txns.size()+extra.size(),matched,diff,batchId);
        return ApiResponse.ok(Map.of("batchNo",batchNo,"channelName",channel.get("channelName"),"matchedCount",matched,"differenceCount",diff));
    }

    @GetMapping("/reconciliation")
    public ApiResponse<List<Map<String,Object>>> reconciliation(@RequestHeader(value="Authorization",required=false) String authorization){AuthService.LoginSession s=readSession(authorization);return ApiResponse.ok(jdbc.queryForList("SELECT b.batch_no AS batchNo,b.statement_date AS statementDate,b.finished_at AS finishedAt,c.channel_name AS channelName,b.platform_count AS platformCount,b.channel_count AS channelCount,b.matched_count AS matchedCount,b.difference_count AS differenceCount,b.status FROM reconciliation_batch b JOIN payment_channel c ON c.id=b.channel_id WHERE b.enterprise_id=? ORDER BY b.id DESC",s.enterpriseId()));}

    @GetMapping("/reconciliation/{batchNo}/details")
    public ApiResponse<List<Map<String,Object>>> reconciliationDetails(@PathVariable String batchNo,@RequestHeader(value="Authorization",required=false) String authorization){AuthService.LoginSession s=readSession(authorization);return ApiResponse.ok(jdbc.queryForList("SELECT d.id,d.difference_type AS differenceType,d.platform_amount AS platformAmount,d.channel_amount AS channelAmount,d.status,t.transaction_no AS transactionNo,st.channel_transaction_no AS channelTransactionNo,o.order_no AS orderNo,st.order_no AS channelOrderNo,st.statement_date AS statementDate,st.import_batch_no AS importBatchNo,t.payer_account_masked AS platformAccount,st.channel_account_masked AS channelAccount,t.request_at AS platformRequestAt,t.callback_at AS platformCallbackAt,st.transaction_time AS channelTransactionTime,TIMESTAMPDIFF(MINUTE,COALESCE(t.callback_at,t.request_at),st.transaction_time) AS minuteDifference,c.channel_name AS channelName,CASE d.difference_type WHEN 'MATCHED' THEN '渠道交易号、金额一致，且交易时间差不超过 5 分钟' WHEN 'PLATFORM_ONLY' THEN '平台有成功交易，但渠道账单未找到相同渠道交易号' WHEN 'CHANNEL_ONLY' THEN '渠道账单有记录，但平台未找到相同渠道交易号' WHEN 'AMOUNT_MISMATCH' THEN '渠道交易号相同，但平台与渠道账单金额不一致' WHEN 'TIME_MISMATCH' THEN '渠道交易号及金额一致，但交易时间差超过 5 分钟' ELSE '待人工核验' END AS differenceReason FROM reconciliation_detail d JOIN reconciliation_batch b ON b.id=d.batch_id LEFT JOIN payment_transaction t ON t.id=d.transaction_id LEFT JOIN payment_order o ON o.id=t.order_id LEFT JOIN channel_statement st ON st.id=d.statement_id LEFT JOIN payment_channel c ON c.id=b.channel_id WHERE b.enterprise_id=? AND b.batch_no=? ORDER BY d.id",s.enterpriseId(),batchNo));}

    @GetMapping("/risks")
    public ApiResponse<List<Map<String,Object>>> risks(@RequestHeader(value="Authorization",required=false) String authorization){AuthService.LoginSession s=readSession(authorization);return ApiResponse.ok(jdbc.queryForList("SELECT r.id,r.order_id AS orderId,r.rule_code AS ruleCode,r.risk_score AS riskScore,r.risk_level AS riskLevel,r.reason_text AS reasonText,r.status,r.disposition,r.created_at AS createdAt,o.order_no AS orderNo,o.amount FROM payment_risk_event r JOIN payment_order o ON o.id=r.order_id WHERE r.enterprise_id=? ORDER BY FIELD(r.risk_level,'HIGH','MEDIUM','LOW'),r.created_at DESC",s.enterpriseId()));}

    @PostMapping("/risks/scan")
    @Transactional
    public ApiResponse<Map<String,Object>> scanRisks(@RequestHeader(value="Authorization",required=false) String authorization){
        AuthService.LoginSession s=adminSession(authorization); long e=s.enterpriseId(); int large=0,highFreq=0,night=0,channel=0,duplicate=0,blacklist=0;
        for(Map<String,Object>o:jdbc.queryForList("SELECT id,amount FROM payment_order WHERE enterprise_id=? AND amount>=200000 AND status NOT IN ('CLOSED','FAILED')",e)) large+=riskIfAbsent(e,number(o.get("id")).longValue(),null,"LARGE_PAYMENT",82,"HIGH","单笔支付金额 "+o.get("amount")+" 元，超过 200,000 元人工复核阈值。");
        for(Map<String,Object>o:jdbc.queryForList("SELECT MAX(id) AS id,COUNT(*) AS cnt FROM payment_order WHERE enterprise_id=? AND created_at>=DATE_SUB(NOW(),INTERVAL 1 DAY) GROUP BY payee_partner_id HAVING COUNT(*)>=3",e)) highFreq+=riskIfAbsent(e,number(o.get("id")).longValue(),null,"HIGH_FREQUENCY",72,"HIGH","同一收款方在 24 小时内出现 "+o.get("cnt")+" 笔支付申请。");
        for(Map<String,Object>o:jdbc.queryForList("SELECT id FROM payment_order WHERE enterprise_id=? AND HOUR(created_at) BETWEEN 0 AND 5 AND status NOT IN ('CLOSED','FAILED')",e)) night+=riskIfAbsent(e,number(o.get("id")).longValue(),null,"NIGHT_PAYMENT",65,"MEDIUM","订单创建时间处于夜间支付窗口，建议人工确认。");
        for(Map<String,Object>o:jdbc.queryForList("SELECT o.id FROM payment_order o JOIN payment_channel c ON c.id=o.selected_channel_id WHERE o.enterprise_id=? AND (c.success_rate<0.9700 OR c.risk_level<>'LOW')",e)) channel+=riskIfAbsent(e,number(o.get("id")).longValue(),null,"ABNORMAL_CHANNEL",55,"MEDIUM","所选渠道成功率低于推荐阈值或渠道风险等级异常。");
        for(Map<String,Object>o:jdbc.queryForList("SELECT MAX(id) AS id,COUNT(*) AS cnt FROM payment_order WHERE enterprise_id=? AND status NOT IN ('CLOSED','FAILED') GROUP BY payee_partner_id,amount,purpose HAVING COUNT(*)>1",e)) duplicate+=riskIfAbsent(e,number(o.get("id")).longValue(),null,"DUPLICATE_PAYMENT",78,"HIGH","同一收款方、金额和用途存在 "+o.get("cnt")+" 笔相似订单，疑似重复付款。");
        for(Map<String,Object>o:jdbc.queryForList("SELECT o.id,b.reason_text AS reason FROM payment_order o JOIN payment_blacklist b ON b.partner_id=o.payee_partner_id AND b.enterprise_id=o.enterprise_id AND b.status='ACTIVE' WHERE o.enterprise_id=? AND o.status NOT IN ('CLOSED','FAILED')",e)) blacklist+=riskIfAbsent(e,number(o.get("id")).longValue(),null,"BLACKLIST",95,"HIGH","收款方命中黑名单："+o.get("reason"));
        int total=large+highFreq+night+channel+duplicate+blacklist;return ApiResponse.ok(Map.of("createdCount",total,"largeCount",large,"highFrequencyCount",highFreq,"nightCount",night,"channelCount",channel,"duplicateCount",duplicate,"blacklistCount",blacklist,"message",total==0?"扫描完成，未发现新风险":"扫描完成，生成 "+total+" 条支付风险"));}

    @PostMapping("/risks/{id}/handle")
    public ApiResponse<Void> handleRisk(@PathVariable long id,@RequestParam String action,@RequestHeader(value="Authorization",required=false) String authorization){AuthService.LoginSession s=adminSession(authorization);String disposition=switch(action){case "release"->"RELEASE";case "freeze"->"FREEZE";case "reject"->"REJECT";default->throw new IllegalArgumentException("无效的风险处理动作");};int changed=jdbc.update("UPDATE payment_risk_event SET status='CONFIRMED',disposition=?,handled_by=?,handled_at=CURRENT_TIMESTAMP(3) WHERE id=? AND enterprise_id=? AND status IN ('OPEN','REVIEWING')",disposition,s.userId(),id,s.enterpriseId());if(changed==0)throw new IllegalArgumentException("风险事件不存在或已处理");return ApiResponse.ok(null);}

    /** 管理员确认入账后，只对刚确认的交易执行增量对账，避免依赖人工点击。 */
    private void autoReconcileApprovedTransaction(long enterpriseId,long userId,long transactionId,long channelId){
        Map<String,Object> txn=jdbc.queryForMap("SELECT channel_transaction_no AS channelNo,amount,COALESCE(callback_at,request_at) AS occurredAt FROM payment_transaction WHERE id=? AND enterprise_id=? AND status='SUCCESS'",transactionId,enterpriseId);
        LocalDate statementDate=jdbc.queryForObject("SELECT COALESCE(MAX(statement_date),CURDATE()) FROM channel_statement WHERE enterprise_id=? AND channel_id=?",LocalDate.class,enterpriseId,channelId);
        String batchNo="REC-AUTO-"+statementDate.toString().replace("-","")+"-"+(System.currentTimeMillis()%100000);
        jdbc.update("INSERT INTO reconciliation_batch (enterprise_id,batch_no,channel_id,statement_date,status,executed_by,started_at) VALUES (?,?,?,?, 'RUNNING',?,CURRENT_TIMESTAMP(3))",enterpriseId,batchNo,channelId,statementDate,userId);
        long batchId=lastId();
        List<Map<String,Object>> statements=jdbc.queryForList("SELECT id,amount,ABS(TIMESTAMPDIFF(MINUTE,?,transaction_time)) AS minuteGap FROM channel_statement WHERE enterprise_id=? AND channel_id=? AND channel_transaction_no=? ORDER BY minuteGap,id LIMIT 1",txn.get("occurredAt"),enterpriseId,channelId,txn.get("channelNo"));
        int matched=0,difference=0,channelCount=statements.size();
        if(statements.isEmpty()){
            jdbc.update("INSERT INTO reconciliation_detail(batch_id,transaction_id,difference_type,platform_amount,status) VALUES (?,?,'PLATFORM_ONLY',?,'OPEN')",batchId,transactionId,txn.get("amount"));difference=1;
        }else{
            Map<String,Object> statement=statements.get(0);long minuteGap=number(statement.get("minuteGap")).longValue();
            String type=number(txn.get("amount")).compareTo(number(statement.get("amount")))!=0?"AMOUNT_MISMATCH":minuteGap>5?"TIME_MISMATCH":"MATCHED";
            jdbc.update("INSERT INTO reconciliation_detail(batch_id,transaction_id,statement_id,difference_type,platform_amount,channel_amount,status) VALUES (?,?,?,?,?,?,?)",batchId,transactionId,statement.get("id"),type,txn.get("amount"),statement.get("amount"),"MATCHED".equals(type)?"RESOLVED":"OPEN");
            if("MATCHED".equals(type)) matched=1; else difference=1;
        }
        jdbc.update("UPDATE reconciliation_batch SET platform_count=1,channel_count=?,matched_count=?,difference_count=?,status='COMPLETED',finished_at=CURRENT_TIMESTAMP(3) WHERE id=?",channelCount,matched,difference,batchId);
    }

    private AuthService.LoginSession readSession(String authorization){AuthService.LoginSession s=auth.requireSession(authorization);auth.requireAnyRole(s,"企业管理员","普通用户");return s;}
    private AuthService.LoginSession businessSession(String authorization){AuthService.LoginSession s=auth.requireSession(authorization);auth.requireAnyRole(s,"企业管理员","普通用户");return s;}
    private AuthService.LoginSession adminSession(String authorization){AuthService.LoginSession s=auth.requireSession(authorization);auth.requireAnyRole(s,"企业管理员");return s;}
    private boolean isAdmin(AuthService.LoginSession session){return session.roles().contains("企业管理员");}
    private String ownershipClause(AuthService.LoginSession session){return isAdmin(session)?"":" AND created_by=?";}
    private Object[] ownershipArgs(long id,AuthService.LoginSession session){return isAdmin(session)?new Object[]{id,session.enterpriseId()}:new Object[]{id,session.enterpriseId(),session.userId()};}
    private List<Map<String,Object>> compatibleMethods(long enterpriseId,BigDecimal amount,String currency,Long requestedMethodId){
        String selected = requestedMethodId == null ? "" : " AND m.id=?";
        Object[] args = requestedMethodId == null ? new Object[]{enterpriseId,amount,currency} : new Object[]{enterpriseId,amount,currency,requestedMethodId};
        return jdbc.queryForList("""
                SELECT m.id AS methodId,c.id,c.channel_code AS channelCode,c.channel_name AS channelName,c.fee_rate AS feeRate,c.fixed_fee AS fixedFee,
                       c.single_limit AS singleLimit,c.success_rate AS successRate,c.avg_response_ms AS avgResponseMs
                FROM payment_method m JOIN payment_channel c ON c.id=m.channel_id
                WHERE m.enterprise_id=? AND m.status='ACTIVE' AND c.status='ACTIVE'
                  AND (c.single_limit IS NULL OR c.single_limit>=?) AND JSON_CONTAINS(c.supported_currencies, JSON_QUOTE(?))
                """ + selected + " ORDER BY c.priority_no,c.fee_rate,c.avg_response_ms LIMIT 1", args);
    }
    private void assertPaymentRiskCleared(long enterpriseId,long orderId) {
        int pending=count("SELECT COUNT(*) FROM payment_risk_event WHERE enterprise_id=? AND order_id=? AND (status IN ('OPEN','REVIEWING') OR disposition IN ('FREEZE','REJECT'))",enterpriseId,orderId);
        if(pending>0) throw new IllegalArgumentException("本订单存在未核验或冻结/拒绝的风险事项，请先由管理员核实并处置，再继续付款或入账");
    }
    private Map<String,Object> recommendedChannel(long enterpriseId,BigDecimal amount,String currency){List<Map<String,Object>>rows=jdbc.queryForList("SELECT id,channel_name AS channelName,fee_rate AS feeRate,fixed_fee AS fixedFee,single_limit AS singleLimit,success_rate AS successRate,avg_response_ms AS avgResponseMs FROM payment_channel WHERE status='ACTIVE' AND (enterprise_id IS NULL OR enterprise_id=?) AND (single_limit IS NULL OR single_limit>=?) AND JSON_CONTAINS(supported_currencies,JSON_QUOTE(?)) ORDER BY priority_no,fee_rate,avg_response_ms LIMIT 1",enterpriseId,amount,currency);if(rows.isEmpty())throw new IllegalArgumentException("没有可承载该金额和币种的渠道");return rows.get(0);}
    private BigDecimal fxRate(String base,String quote){if(base.equals(quote))return BigDecimal.ONE;List<BigDecimal>rates=jdbc.queryForList("SELECT rate FROM payment_fx_rate WHERE base_currency=? AND quote_currency=? AND status='ACTIVE' ORDER BY effective_at DESC LIMIT 1",BigDecimal.class,base,quote);if(rates.isEmpty())throw new IllegalArgumentException("暂未配置 "+base+"/"+quote+" 汇率，无法进行跨境支付试算");return rates.get(0);}
    /** 在订单创建及支付成功时即时写入可见预警；批量扫描继续补查高频、夜间等跨订单风险。 */
    private void detectOrderRisks(long enterpriseId,long orderId,BigDecimal amount,long partnerId,long channelId,String purpose){
        if(amount.compareTo(BigDecimal.valueOf(200000))>=0) riskIfAbsent(enterpriseId,orderId,null,"LARGE_PAYMENT",82,"HIGH","单笔支付金额 "+amount+" 元，超过 200,000 元人工复核阈值。");
        Integer same=count("SELECT COUNT(*) FROM payment_order WHERE enterprise_id=? AND payee_partner_id=? AND amount=? AND purpose=? AND status NOT IN ('CLOSED','FAILED')",enterpriseId,partnerId,amount,purpose);
        if(same!=null&&same>1) riskIfAbsent(enterpriseId,orderId,null,"DUPLICATE_PAYMENT",78,"HIGH","同一收款方、金额和用途已存在 "+same+" 笔相似订单，疑似重复付款。");
        Integer black=count("SELECT COUNT(*) FROM payment_blacklist WHERE enterprise_id=? AND partner_id=? AND status='ACTIVE'",enterpriseId,partnerId);
        if(black!=null&&black>0) riskIfAbsent(enterpriseId,orderId,null,"BLACKLIST",95,"HIGH","收款方命中企业黑名单，需管理员人工处置。");
        List<Map<String,Object>> channel=jdbc.queryForList("SELECT success_rate AS successRate,risk_level AS riskLevel FROM payment_channel WHERE id=?",channelId);
        if(!channel.isEmpty()&&(number(channel.get(0).get("successRate")).compareTo(BigDecimal.valueOf(.9700))<0||!"LOW".equals(channel.get(0).get("riskLevel")))) riskIfAbsent(enterpriseId,orderId,null,"ABNORMAL_CHANNEL",55,"MEDIUM","所选渠道成功率低于推荐阈值或渠道风险等级异常。");
    }
    private void createLargeRiskIfNeeded(long enterpriseId,long orderId,Long transactionId,BigDecimal amount){if(amount.compareTo(new BigDecimal("200000"))<0)return;Integer exists=jdbc.queryForObject("SELECT COUNT(*) FROM payment_risk_event WHERE enterprise_id=? AND order_id=? AND rule_code='LARGE_PAYMENT' AND status IN ('OPEN','REVIEWING','CONFIRMED')",Integer.class,enterpriseId,orderId);if(exists==0)jdbc.update("INSERT INTO payment_risk_event(enterprise_id,order_id,transaction_id,rule_code,risk_score,risk_level,reason_text,status) VALUES (?,?,?,'LARGE_PAYMENT',82,'HIGH',?,'OPEN')",enterpriseId,orderId,transactionId,"单笔支付金额 "+amount+" 元，超过 200,000 元人工复核阈值。");}
    private int riskIfAbsent(long enterpriseId,long orderId,Long transactionId,String rule, int score,String level,String reason){Integer x=jdbc.queryForObject("SELECT COUNT(*) FROM payment_risk_event WHERE enterprise_id=? AND order_id=? AND rule_code=? AND status IN ('OPEN','REVIEWING','CONFIRMED')",Integer.class,enterpriseId,orderId,rule);if(x!=null&&x>0)return 0;jdbc.update("INSERT INTO payment_risk_event(enterprise_id,order_id,transaction_id,rule_code,risk_score,risk_level,reason_text,status) VALUES (?,?,?,?,?,?,?,'OPEN')",enterpriseId,orderId,transactionId,rule,score,level,reason);return 1;}
    private BigDecimal scalar(String sql,long enterpriseId){BigDecimal value=jdbc.queryForObject(sql,BigDecimal.class,enterpriseId);return value==null?BigDecimal.ZERO:value;}
    private int count(String sql,Object...args){Integer v=jdbc.queryForObject(sql,Integer.class,args);return v==null?0:v;}
    private BigDecimal number(Object value){return value==null?BigDecimal.ZERO:new BigDecimal(String.valueOf(value));}
    private long lastId(){Long id=jdbc.queryForObject("SELECT LAST_INSERT_ID()",Long.class);return id==null?0:id;}
    public record OrderRequest(long payeePartnerId,@DecimalMin(value="0.01") BigDecimal amount,@NotBlank String purpose,Long paymentMethodId,String currency,Long payableId,Long fundingApplicationId){}
}


