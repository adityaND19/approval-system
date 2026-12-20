package com.company.approval_system.service;

import com.company.approval_system.dto.ApprovalActionDto;
import com.company.approval_system.dto.CreateRequestDto;
import com.company.approval_system.dto.RequestResponse;
import com.company.approval_system.entity.ApprovalHistory;
import com.company.approval_system.entity.Request;
import com.company.approval_system.entity.User;
import com.company.approval_system.enums.ApprovalAction;
import com.company.approval_system.enums.RequestStatus;
import com.company.approval_system.enums.RequestType;
import com.company.approval_system.enums.Role;
import com.company.approval_system.exception.InvalidRequestException;
import com.company.approval_system.exception.UnauthorizedException;
import com.company.approval_system.repository.ApprovalHistoryRepository;
import com.company.approval_system.repository.RequestRepository;
import com.company.approval_system.repository.UserRepository;
import com.company.approval_system.security.UserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class RequestServiceTest {
    @Mock
    private RequestRepository requestRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private ApprovalHistoryRepository approvalHistoryRepository;
    @InjectMocks
    private RequestService requestService;
    private User employee;
    private User manager;
    private UserPrincipal employeePrincipal;
    private UserPrincipal managerPrincipal;
    private UserPrincipal adminPrincipal;

    @BeforeEach
    void setUp(){
        manager = User.builder()
                .id(1L)
                .email("manager@company.com")
                .fullName("Manager User")
                .role(Role.MANAGER)
                .build();

        employee = User.builder()
                .id(2L)
                .email("employee@company.com")
                .fullName("Employee User")
                .role(Role.EMPLOYEE)
                .manager(manager)
                .build();

        employeePrincipal = new UserPrincipal(
                employee.getId(),
                employee.getEmail(),
                "password",
                employee.getRole(),
                true
        );

        managerPrincipal = new UserPrincipal(
                manager.getId(),
                manager.getEmail(),
                "password",
                manager.getRole(),
                true
        );

        adminPrincipal = new UserPrincipal(
                99L,
                "admin@company.com",
                "password",
                Role.ADMIN,
                true
        );
    }

    @Test
    void createRequest_WithValidLeaveRequest_ShouldSucceed(){
        //Arrange
        CreateRequestDto dto = new CreateRequestDto();
        dto.setRequestType(RequestType.LEAVE);
        dto.setTitle("Four days Leave");
        dto.setDescription("Family Emergency!");
        dto.setStartDate(LocalDate.now().plusDays(4));
        dto.setEndDate(LocalDate.now().plusDays(8));

        Request savedRequest = Request.builder()
                .id(1L)
                .requestType(dto.getRequestType())
                .title(dto.getTitle())
                .description(dto.getDescription())
                .status(RequestStatus.PENDING)
                .createdBy(employee)
                .approver(manager)
                .startDate(dto.getStartDate())
                .endDate(dto.getEndDate())
                .build();

        when(userRepository.findById(employee.getId())).thenReturn(Optional.of(employee));
        when(requestRepository.save(any(Request.class))).thenReturn(savedRequest);

        //Act
        RequestResponse response = requestService.createRequest(dto, employeePrincipal);

        //Assert
        assertNotNull(response);
        assertEquals(RequestType.LEAVE, response.getRequestType());
        assertEquals(RequestStatus.PENDING, response.getStatus());
        assertEquals(employee.getId(), response.getCreatedById());
        assertEquals(manager.getId(), response.getApproverId());
        verify(requestRepository, times(1)).save(any(Request.class));
    }

    @Test
    void createRequest_WithMissingDatesForLeave_ShouldThrowException(){
        //Arrange
        CreateRequestDto dto = new CreateRequestDto();
        dto.setRequestType(RequestType.LEAVE);
        dto.setTitle("Annual Leave");
        dto.setDescription("Taking annual leave for vacation");
        //Missing start and end dates

        //when(userRepository.findById(employee.getId())).thenReturn(Optional.of(employee));

        //Act & Assert
        InvalidRequestException exception = assertThrows(
                InvalidRequestException.class,
                ()->requestService.createRequest(dto, employeePrincipal)
        );

        assertTrue(exception.getMessage().contains("require start date and end date"));
        verify(requestRepository, never()).save(any());
    }


    @Test
    void createRequest_WhenUserHasNoManager_ShouldThrowException(){
        //Arrange
        employee.setManager(null);

        CreateRequestDto dto = new CreateRequestDto();
        dto.setRequestType(RequestType.LEAVE);
        dto.setTitle("Annual Leave");
        dto.setDescription("Taking annual Leave");
        dto.setStartDate(LocalDate.now().plusDays(7));
        dto.setEndDate(LocalDate.now().plusDays(14));

        when(userRepository.findById(employee.getId())).thenReturn(Optional.of(employee));

        //Act & Assert
        InvalidRequestException exception = assertThrows(
                InvalidRequestException.class,
                ()->requestService.createRequest(dto, employeePrincipal)
        );

        assertTrue(exception.getMessage().contains("No manager assigned"));
        verify(requestRepository, never()).save(any(Request.class));
    }

    @Test
    void createRequest_WithEndDateBeforeStartDate_ShouldThrowException(){
        //Arrange
        CreateRequestDto dto = new CreateRequestDto();
        dto.setRequestType(RequestType.LEAVE);
        dto.setTitle("Annual Leave");
        dto.setDescription("Invalid date range");
        dto.setStartDate(LocalDate.now().plusDays(14));
        dto.setEndDate(LocalDate.now().plusDays(7)); //before start date

        //when(userRepository.findById(employee.getId())).thenReturn(Optional.of(employee));

        //Act & Assert
        InvalidRequestException exception = assertThrows(
                InvalidRequestException.class,
                ()->requestService.createRequest(dto, employeePrincipal)
        );

        assertTrue(exception.getMessage().contains("End date cannot be before start date"));
        verify(requestRepository, never()).save(any());
    }

    @Test
    void approveRequest_WithAssignedManager_ShouldApproveAndRecordHistory() {
        Request request = Request.builder()
                .id(10L)
                .requestType(RequestType.LEAVE)
                .title("Vacation Leave")
                .description("Annual family trip")
                .status(RequestStatus.PENDING)
                .createdBy(employee)
                .approver(manager)
                .build();

        ApprovalActionDto dto = new ApprovalActionDto(ApprovalAction.APPROVED, "Looks good");

        when(requestRepository.findById(10L)).thenReturn(Optional.of(request));
        when(requestRepository.save(any(Request.class))).thenAnswer(inv -> inv.getArgument(0));
        when(userRepository.findById(manager.getId())).thenReturn(Optional.of(manager));

        RequestResponse response = requestService.approveRequest(10L, dto, managerPrincipal);

        assertEquals(RequestStatus.APPROVED, response.getStatus());
        verify(approvalHistoryRepository, times(1)).save(any(ApprovalHistory.class));
    }

    @Test
    void approveRequest_WithMismatchedAction_ShouldThrowException() {
        ApprovalActionDto dto = new ApprovalActionDto(ApprovalAction.REJECTED, "Wrong endpoint");

        assertThrows(
                InvalidRequestException.class,
                () -> requestService.approveRequest(10L, dto, managerPrincipal)
        );
        verify(requestRepository, never()).save(any());
    }

    @Test
    void rejectRequest_WithUnassignedManager_ShouldThrowUnauthorized() {
        UserPrincipal otherManager = new UserPrincipal(50L, "other@company.com", "pw", Role.MANAGER, true);
        Request request = Request.builder()
                .id(11L)
                .requestType(RequestType.EXPENSE)
                .title("Client Dinner")
                .description("Dinner with client team")
                .status(RequestStatus.PENDING)
                .createdBy(employee)
                .approver(manager)
                .build();

        ApprovalActionDto dto = new ApprovalActionDto(ApprovalAction.REJECTED, "Not my team");
        when(requestRepository.findById(11L)).thenReturn(Optional.of(request));

        assertThrows(
                UnauthorizedException.class,
                () -> requestService.rejectRequest(11L, dto, otherManager)
        );
        verify(approvalHistoryRepository, never()).save(any());
    }

    @Test
    void getRequestById_AsAdmin_ShouldBeAllowed() {
        Request request = Request.builder()
                .id(12L)
                .requestType(RequestType.ASSET)
                .title("New Monitor")
                .description("Need a 27-inch monitor")
                .status(RequestStatus.PENDING)
                .createdBy(employee)
                .approver(manager)
                .build();

        when(requestRepository.findById(12L)).thenReturn(Optional.of(request));

        RequestResponse response = requestService.getRequestById(12L, adminPrincipal);

        assertEquals(12L, response.getId());
    }

    @Test
    void getRequestById_AsUnrelatedUser_ShouldThrowUnauthorized() {
        UserPrincipal stranger = new UserPrincipal(77L, "stranger@company.com", "pw", Role.EMPLOYEE, true);
        Request request = Request.builder()
                .id(13L)
                .requestType(RequestType.ASSET)
                .title("New Keyboard")
                .description("Replacement mechanical keyboard")
                .status(RequestStatus.PENDING)
                .createdBy(employee)
                .approver(manager)
                .build();

        when(requestRepository.findById(13L)).thenReturn(Optional.of(request));

        assertThrows(
                UnauthorizedException.class,
                () -> requestService.getRequestById(13L, stranger)
        );
    }
}
