package ddd.wave.config;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import ddd.wave.entity.Role;
import ddd.wave.entity.SuperAdmin;
import ddd.wave.entity.User;
import ddd.wave.repo.RoleRepository;
import ddd.wave.repo.UserRepository;

@Configuration
public class SuperAdminConfig {
	
	@Value("${app.superadmin.username}")
	private String superAdminUsername;
	
	@Value("${app.superadmin.fullname}")
	private String superAdminFullName;

	@Value("${app.superadmin.password}")
	private String superAdminPassword;

	@Value("${app.superadmin.email}")
	private String superAdminEmail;

	@Autowired
	private RoleRepository roleRepository;
	
    @Bean
    public CommandLineRunner createSuperAdmin(UserRepository userRepository, BCryptPasswordEncoder bCryptPasswordEncoder) {
        return args -> {
            if (userRepository.findByUsername("superadmin").isEmpty()) {
                User superAdmin = new SuperAdmin();
                superAdmin.setUsername(superAdminEmail);
                superAdmin.setFullName(superAdminFullName);
                superAdmin.setEmail(superAdminEmail);
                superAdmin.setPassword(bCryptPasswordEncoder.encode(superAdminPassword));
                
        		Role role = new Role();
        		role.setName("ROLE_SUPERADMIN");
        		
        		if(roleRepository.findByName("SUPERADMIN")==null) {
        			roleRepository.save(role);
        		}
        		Set<Role> names = Set.of(role);
    			superAdmin.setRoles(names);
                superAdmin.setActive(true);

                userRepository.save(superAdmin);
                System.out.println("Super Admin created!");
            } else {
                System.out.println("Super Admin already exists. Skipping creation.");
            }
        };
    }
}
