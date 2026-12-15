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
            // The account is stored with the configured email as its username, so look it up
            // by email (or username) instead of the hard-coded "superadmin" literal.
            boolean alreadyExists = userRepository.findByEmail(superAdminEmail).isPresent()
                    || userRepository.findByUsername(superAdminUsername).isPresent()
                    || userRepository.findByUsername(superAdminEmail).isPresent();

            if (!alreadyExists) {
                User superAdmin = new SuperAdmin();
                superAdmin.setUsername(superAdminEmail);
                superAdmin.setFullName(superAdminFullName);
                superAdmin.setEmail(superAdminEmail);
                superAdmin.setPassword(bCryptPasswordEncoder.encode(superAdminPassword));
                
        		Role role = roleRepository.findByName("ROLE_SUPERADMIN");
        		if (role == null) {
        			role = new Role();
        			role.setName("ROLE_SUPERADMIN");
        			role = roleRepository.save(role);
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
