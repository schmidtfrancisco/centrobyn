package ar.org.centroblancoynegro.gestion.config;

import ar.org.centroblancoynegro.gestion.auth.CsrfCookieFilter;
import ar.org.centroblancoynegro.gestion.auth.ExpiredSessionHandler;
import ar.org.centroblancoynegro.gestion.auth.ForbiddenHandler;
import ar.org.centroblancoynegro.gestion.auth.LoginHandlers;
import ar.org.centroblancoynegro.gestion.auth.LoginUserDetailsService;
import ar.org.centroblancoynegro.gestion.billableconcepts.BillableConceptController;
import ar.org.centroblancoynegro.gestion.billingperiods.BillingPeriodController;
import ar.org.centroblancoynegro.gestion.charges.ChargeController;
import ar.org.centroblancoynegro.gestion.clubsettings.ClubSettingsController;
import ar.org.centroblancoynegro.gestion.collectionfollowup.CollectionFollowUpController;
import ar.org.centroblancoynegro.gestion.disciplinegroups.DisciplineGroupController;
import ar.org.centroblancoynegro.gestion.disciplines.DisciplineController;
import ar.org.centroblancoynegro.gestion.enrollments.EnrollmentController;
import ar.org.centroblancoynegro.gestion.familygroups.FamilyGroupController;
import ar.org.centroblancoynegro.gestion.cashtransactions.CashTransactionController;
import ar.org.centroblancoynegro.gestion.financialaccounts.FinancialAccountController;
import ar.org.centroblancoynegro.gestion.membercategories.MemberCategoryController;
import ar.org.centroblancoynegro.gestion.members.MemberController;
import ar.org.centroblancoynegro.gestion.paymentmethods.PaymentMethodController;
import ar.org.centroblancoynegro.gestion.payments.PaymentController;
import ar.org.centroblancoynegro.gestion.reports.AccountStatementController;
import ar.org.centroblancoynegro.gestion.reports.IncomeDetailController;
import ar.org.centroblancoynegro.gestion.reports.IncomeExpenseController;
import ar.org.centroblancoynegro.gestion.teachers.TeacherController;
import ar.org.centroblancoynegro.gestion.thirdparties.ThirdPartyController;
import ar.org.centroblancoynegro.gestion.users.UserController;
import jakarta.servlet.DispatcherType;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.AccountStatusUserDetailsChecker;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.session.SessionRegistryImpl;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.session.HttpSessionEventPublisher;

/**
 * Seguridad de la API.
 *
 * <ul>
 *   <li>Sesión en la memoria del backend (sin Spring Session), en una cookie
 *       HttpOnly. Se permiten varias sesiones abiertas por usuario, y se
 *       registran para poder cerrarlas todas (al desactivar a un usuario o
 *       cambiarle los roles).</li>
 *   <li>Al entrar se genera un identificador de sesión nuevo (protección contra
 *       la fijación de sesión, el comportamiento por defecto).</li>
 *   <li>CSRF con el token en la cookie XSRF-TOKEN, que vuelve en el encabezado
 *       X-XSRF-TOKEN (lo que espera Angular).</li>
 *   <li>Permisos por rol: sin el rol pedido, 403 FORBIDDEN; sin sesión,
 *       401 UNAUTHENTICATED.</li>
 * </ul>
 */
@Configuration
public class SecurityConfig {

    public static final String LOGIN_URL = "/api/auth/login";

    /** Contraseñas guardadas como {@code {bcrypt}} + hash. */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    /** Las sesiones abiertas de cada usuario, en memoria. */
    @Bean
    public SessionRegistry sessionRegistry() {
        return new SessionRegistryImpl();
    }

    /** Avisa al registro cuando una sesión se cierra o vence, para que la olvide. */
    @Bean
    public HttpSessionEventPublisher httpSessionEventPublisher() {
        return new HttpSessionEventPublisher();
    }

    /**
     * Comprueba primero la contraseña y después el estado de la cuenta. Así un
     * usuario desactivado con una contraseña incorrecta recibe "Correo o contraseña
     * incorrectos", y solo con la contraseña correcta se entera de que está
     * desactivado. (Por defecto Spring revisa el estado antes que la contraseña.)
     */
    private static AuthenticationProvider authenticationProvider(LoginUserDetailsService userDetailsService,
                                                                 PasswordEncoder passwordEncoder) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder);
        provider.setPreAuthenticationChecks(user -> { });
        provider.setPostAuthenticationChecks(new AccountStatusUserDetailsChecker());
        return provider;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
                                                   LoginUserDetailsService userDetailsService,
                                                   PasswordEncoder passwordEncoder,
                                                   LoginHandlers loginHandlers,
                                                   ForbiddenHandler forbiddenHandler,
                                                   SessionRegistry sessionRegistry,
                                                   ExpiredSessionHandler expiredSessionHandler) throws Exception {
        String financialAccounts = FinancialAccountController.PATH;
        String memberCategories = MemberCategoryController.PATH;
        String disciplines = DisciplineController.PATH;
        String disciplineGroups = DisciplineGroupController.PATH;
        String teachers = TeacherController.PATH;
        String members = MemberController.PATH;
        String familyGroups = FamilyGroupController.PATH;
        String thirdParties = ThirdPartyController.PATH;
        String users = UserController.PATH;
        String clubSettings = ClubSettingsController.PATH;
        String billableConcepts = BillableConceptController.PATH;
        String enrollments = EnrollmentController.PATH;
        String billingPeriods = BillingPeriodController.PATH;
        String charges = ChargeController.PATH;
        String payments = PaymentController.PATH;
        String paymentMethods = PaymentMethodController.PATH;
        String cashTransactions = CashTransactionController.PATH;
        String incomeExpense = IncomeExpenseController.PATH;
        String incomeDetail = IncomeDetailController.PATH;
        String accountStatement = AccountStatementController.PATH;
        String collectionFollowUp = CollectionFollowUpController.PATH;
        http
                .authenticationManager(new ProviderManager(
                        authenticationProvider(userDetailsService, passwordEncoder)))
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(LOGIN_URL).permitAll()
                        // Cuentas financieras (US-67): la secretaría solo las ve.
                        .requestMatchers(HttpMethod.GET, financialAccounts, financialAccounts + "/**")
                                .hasAnyRole("ADMIN", "ACCOUNTANT", "STAFF")
                        .requestMatchers(financialAccounts, financialAccounts + "/**")
                                .hasAnyRole("ADMIN", "ACCOUNTANT")
                        // Categorías de socio (US-12): las ve cualquiera con sesión
                        // (el alta de socio elige la categoría); las administra el administrador.
                        .requestMatchers(HttpMethod.GET, memberCategories, memberCategories + "/**")
                                .authenticated()
                        .requestMatchers(memberCategories, memberCategories + "/**")
                                .hasRole("ADMIN")
                        // Disciplinas (US-17): las ve cualquiera con sesión; las administra el administrador.
                        .requestMatchers(HttpMethod.GET, disciplines, disciplines + "/**")
                                .authenticated()
                        .requestMatchers(disciplines, disciplines + "/**")
                                .hasRole("ADMIN")
                        // Grupos de disciplinas, sus inscriptos y sus cobros (US-35, US-19, US-22, US-32 y US-103):
                        // secretaría y administrador.
                        .requestMatchers(disciplineGroups, disciplineGroups + "/**")
                                .hasAnyRole("ADMIN", "STAFF")
                        // Profesores (US-28, US-26 y US-25) y los cobros de sus grupos (US-103):
                        // secretaría y administrador.
                        .requestMatchers(teachers, teachers + "/**")
                                .hasAnyRole("ADMIN", "STAFF")
                        // Socios, sus responsables, sus actividades, sus cargos y grupos familiares
                        // (US-1, US-2, US-3, US-9, US-11, US-31, US-47 y US-48): secretaría y administrador.
                        // El buscador de personas lo puede usar cualquiera con sesión.
                        .requestMatchers(members, members + "/**", familyGroups, familyGroups + "/**")
                                .hasAnyRole("ADMIN", "STAFF")
                        // Inscripciones (US-29 y US-30): secretaría y administrador.
                        .requestMatchers(enrollments, enrollments + "/**")
                                .hasAnyRole("ADMIN", "STAFF")
                        // Previa de la generación del mes (US-43): secretaría y administrador.
                        .requestMatchers(HttpMethod.GET, billingPeriods + "/*/*/preview")
                                .hasAnyRole("ADMIN", "STAFF")
                        // Períodos de facturación (US-48): secretaría y administrador. El contador
                        // los ve, para filtrar los cargos (US-45).
                        .requestMatchers(HttpMethod.GET, billingPeriods, billingPeriods + "/**")
                                .hasAnyRole("ADMIN", "STAFF", "ACCOUNTANT")
                        .requestMatchers(billingPeriods, billingPeriods + "/**")
                                .hasAnyRole("ADMIN", "STAFF")
                        // Listado de cargos (US-45): también lo ve el contador.
                        .requestMatchers(HttpMethod.GET, charges)
                                .hasAnyRole("ADMIN", "STAFF", "ACCOUNTANT")
                        // Anular un cargo (US-46): secretaría y administrador.
                        .requestMatchers(charges, charges + "/**")
                                .hasAnyRole("ADMIN", "STAFF")
                        // Movimientos manuales (US-68) y lectura de los medios de pago.
                        .requestMatchers(HttpMethod.GET, paymentMethods)
                                .hasAnyRole("ADMIN", "STAFF", "ACCOUNTANT")
                        .requestMatchers(cashTransactions, cashTransactions + "/**")
                                .hasAnyRole("ADMIN", "STAFF", "ACCOUNTANT")
                        // Consulta de cobros (US-54): también la ve el contador.
                        .requestMatchers(HttpMethod.GET, payments, payments + "/**")
                                .hasAnyRole("ADMIN", "STAFF", "ACCOUNTANT")
                        // Cobros de cargos (US-51): secretaría y administrador.
                        .requestMatchers(payments, payments + "/**", paymentMethods, paymentMethods + "/**")
                                .hasAnyRole("ADMIN", "STAFF")
                        // Ingresos y egresos por cuenta (US-107), ingresos detallados (US-108) y
                        // resumen de una cuenta financiera (US-109), y sus exportaciones (US-110): contador,
                        // secretaría y administrador.
                        .requestMatchers(incomeExpense, incomeExpense + "/**", incomeDetail, incomeDetail + "/**",
                                accountStatement, accountStatement + "/**")
                                .hasAnyRole("ADMIN", "STAFF", "ACCOUNTANT")
                        // Seguimiento de los cobradores (US-83): secretaría y administrador.
                        .requestMatchers(collectionFollowUp, collectionFollowUp + "/**")
                                .hasAnyRole("ADMIN", "STAFF")
                        // Terceros (US-64): los administra la secretaría; el contador los ve.
                        .requestMatchers(HttpMethod.GET, thirdParties, thirdParties + "/**")
                                .hasAnyRole("ADMIN", "STAFF", "ACCOUNTANT")
                        .requestMatchers(thirdParties, thirdParties + "/**")
                                .hasAnyRole("ADMIN", "STAFF")
                        // Usuarios y roles (US-96): solo el administrador.
                        .requestMatchers(users, users + "/**").hasRole("ADMIN")
                        // Configuración del club (US-99): solo el administrador.
                        .requestMatchers(clubSettings, clubSettings + "/**").hasRole("ADMIN")
                        // Conceptos cobrables (US-79): los ve cualquiera con sesión (otras pantallas
                        // los eligen); los administran la secretaría y el administrador.
                        .requestMatchers(HttpMethod.GET, billableConcepts, billableConcepts + "/**")
                                .authenticated()
                        .requestMatchers(billableConcepts, billableConcepts + "/**")
                                .hasAnyRole("ADMIN", "STAFF")
                        .anyRequest().authenticated())
                .formLogin(form -> form
                        // La pantalla de ingreso es de Angular: así Spring no genera la suya.
                        .loginPage("/login")
                        .loginProcessingUrl(LOGIN_URL)
                        .usernameParameter("email")
                        .passwordParameter("password")
                        .successHandler(loginHandlers)
                        .failureHandler(loginHandlers))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(loginHandlers)
                        .accessDeniedHandler(forbiddenHandler))
                // Sin límite de sesiones por usuario; el registro permite cerrarlas desde afuera.
                .sessionManagement(session -> session
                        .maximumSessions(-1)
                        .sessionRegistry(sessionRegistry)
                        .expiredSessionStrategy(expiredSessionHandler))
                .csrf(csrf -> csrf.spa())
                .addFilterAfter(new CsrfCookieFilter(), CsrfFilter.class)
                // Sin pedidos guardados: es una API, no hay a dónde volver después de entrar.
                .requestCache(cache -> cache.disable())
                // Salir del sistema es de otra historia.
                .logout(AbstractHttpConfigurer::disable);
        return http.build();
    }
}
